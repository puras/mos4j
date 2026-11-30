package net.hegq.mos4j.model.protocol.azure.document;

import net.hegq.mos4j.core.CancellationToken;
import net.hegq.mos4j.model.Source;
import net.hegq.mos4j.model.StatusError;
import net.hegq.mos4j.model.TaskStatus;
import net.hegq.mos4j.model.file.Block;
import net.hegq.mos4j.model.file.FileHandle;
import net.hegq.mos4j.model.support.FakeModelServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Azure 文档智能适配器的守护（对本地假服务，不出网）。
 *
 * <p><b>守的是四件事</b>：提交报文与轮询地址（响应头里）、状态映射（不猜）、
 * 页 / 行 / 表格保结构、以及失败原因不丢。
 */
class AzureDocumentModelTest {

    private FakeModelServer server;
    private AzureDocumentModel model;

    @BeforeEach
    void setUp() throws IOException {
        server = new FakeModelServer();
        model = new AzureDocumentModel(
                new AzureDocumentConnection("key-123", server.baseUrl(), null, "prebuilt-layout"));
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    @DisplayName("提交：字节走 base64，轮询地址从响应头拿")
    void submitUsesBase64AndTakesTheOperationLocation() {
        server.header("Operation-Location", server.baseUrl() + "/operations/op-1");
        server.enqueueJson("{\"opId\":\"op-1\",\"status\":\"notStarted\"}");
        FileHandle handle = model.submit(
                new Source.InMemory("hello".getBytes(StandardCharsets.UTF_8), "application/pdf"),
                CancellationToken.none());
        assertEquals(TaskStatus.PENDING, handle.status());
        assertEquals(server.baseUrl() + "/operations/op-1", handle.taskId());
        String body = server.lastRequestBody();
        assertTrue(body.contains("\"base64Source\":\"" 
                + Base64.getEncoder().encodeToString("hello".getBytes(StandardCharsets.UTF_8))
                + "\""), body);
        assertTrue(server.lastPath().contains("/documentintelligence/documentModels/prebuilt-layout:analyze"),
                server.lastPath());
        assertTrue(server.lastRequestUri().contains("api-version=2024-11-30"), server.lastRequestUri());
        assertEquals("key-123", server.lastHeader("ocp-apim-subscription-key"));
    }

    @Test
    @DisplayName("提交：远端地址走 urlSource（框架不替宿主下载）")
    void submitUsesUrlSourceForRemoteFiles() {
        server.header("Operation-Location", server.baseUrl() + "/operations/op-2");
        server.enqueueJson("{}");
        model.submit(new Source.OnUrl(URI.create("https://example.com/a.pdf"), "application/pdf"),
                CancellationToken.none());
        assertTrue(server.lastRequestBody().contains("\"urlSource\":\"https://example.com/a.pdf\""),
                server.lastRequestBody());
        assertFalse(server.lastRequestBody().contains("base64Source"), server.lastRequestBody());
    }

    @Test
    @DisplayName("提交：没有轮询地址就当场报错（不能给一个查不了的句柄）")
    void submitWithoutOperationLocationFailsClosed() {
        server.enqueueJson("{}");
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> model.submit(new Source.InMemory(new byte[]{1}, "application/pdf"),
                        CancellationToken.none()));
        assertTrue(error.getMessage().contains("Operation-Location"), error.getMessage());
    }

    @Test
    @DisplayName("轮询：执行中 → 成功，页 / 行 / 表格都保留")
    void refreshKeepsTheStructure() {
        server.enqueueJson("{\"status\":\"running\",\"percentComplete\":40}");
        FileHandle running = model.refresh(FileHandle.pending(server.baseUrl() + "/operations/op-1"));
        assertEquals(TaskStatus.RUNNING, running.status());

        server.enqueueJson("""
                {"status":"succeeded","analyzeResult":{"pages":[
                  {"pageNumber":1,"lines":[{"content":"第一行"},{"content":"第二行"}],
                   "tables":[{"rowCount":2,"columnCount":2,"cells":[
                     {"rowIndex":0,"columnIndex":0,"content":"A"},
                     {"rowIndex":0,"columnIndex":1,"content":"B"},
                     {"rowIndex":1,"columnIndex":0,"content":"C"},
                     {"rowIndex":1,"columnIndex":1,"content":"D"}]}]},
                  {"pageNumber":2,"lines":[{"content":"第三页第一行"}]}]}}
                """);
        FileHandle done = model.refresh(FileHandle.pending(server.baseUrl() + "/operations/op-1"));
        assertEquals(TaskStatus.SUCCEEDED, done.status());
        List<Block> blocks = done.document().blocks();
        assertEquals(4, blocks.size());
        assertEquals("line", blocks.get(0).type());
        assertEquals("第一行", blocks.get(0).text());
        assertEquals(1, blocks.get(0).page());
        assertEquals("table", blocks.get(2).type());
        assertEquals("A\tB\nC\tD", blocks.get(2).text());
        assertEquals(2, blocks.get(3).page());
        assertEquals(null, done.document().usage(), "这家的口径是页数与词数，不假装成 token");
    }

    @Test
    @DisplayName("轮询：失败带原因")
    void failureCarriesReason() {
        server.enqueueJson("{\"status\":\"failed\",\"error\":{\"code\":\"InvalidRequest\","
                + "\"message\":\"文件损坏\"}}");
        FileHandle failed = model.refresh(FileHandle.pending(server.baseUrl() + "/operations/op-1"));
        assertEquals(TaskStatus.FAILED, failed.status());
        assertTrue(failed.errorMessage().contains("文件损坏"), failed.errorMessage());
    }

    @Test
    @DisplayName("轮询：不认识的状态落到 UNKNOWN（不猜）")
    void unknownStatusIsNotGuessed() {
        server.enqueueJson("{\"status\":\"weird-new-state\"}");
        FileHandle handle = model.refresh(FileHandle.pending(server.baseUrl() + "/operations/op-1"));
        assertEquals(TaskStatus.UNKNOWN, handle.status());
        assertFalse(handle.terminal());
    }

    @Test
    @DisplayName("服务端报错：状态码穿透成 StatusError")
    void httpFailureBecomesStatusError() {
        server.enqueueStatus(401, "{\"error\":{\"code\":\"Unauthorized\",\"message\":\"密钥不对\"}}");
        StatusError error = assertThrows(StatusError.class,
                () -> model.submit(new Source.InMemory(new byte[]{1}, "application/pdf"),
                        CancellationToken.none()));
        assertEquals(401, error.statusCode());
        assertTrue(error.getMessage().contains("密钥不对"), error.getMessage());
    }

    @Test
    @DisplayName("密钥不进日志")
    void connectionDoesNotEchoKey() {
        String text = new AzureDocumentConnection("key-secret", "https://x", null, "prebuilt-layout")
                .toString();
        assertFalse(text.contains("key-secret"), text);
        assertTrue(text.contains("***"), text);
    }

    @Test
    @DisplayName("只用文本内容时也留一个块（不丢内容）")
    void plainContentBecomesOneBlock() {
        server.enqueueJson("{\"status\":\"succeeded\",\"analyzeResult\":{\"content\":\"整篇文本\"}}");
        FileHandle done = model.refresh(FileHandle.pending(server.baseUrl() + "/operations/op-1"));
        List<Block> blocks = done.document().blocks();
        assertEquals(1, blocks.size());
        assertEquals("text", blocks.get(0).type());
        assertEquals("整篇文本", blocks.get(0).text());
        assertEquals(null, blocks.get(0).page());
    }
}
