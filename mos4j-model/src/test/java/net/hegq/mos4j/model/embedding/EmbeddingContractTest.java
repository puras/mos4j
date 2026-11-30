package net.hegq.mos4j.model.embedding;

import net.hegq.mos4j.model.Usage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 嵌入契约的守护：顺序、维度、格式、空输入。 */
class EmbeddingContractTest {

    @Test
    @DisplayName("空输入 / 空白文本 fail-closed（不发请求，也不返回空向量）")
    void emptyInputsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new EmbeddingRequest(null, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new EmbeddingRequest(List.of(), null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new EmbeddingRequest(Arrays.asList("好的", "  "), null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new EmbeddingRequest(Arrays.asList("好的", null), null, null));
    }

    @Test
    @DisplayName("维度必须是正数（0 与负数都是非法旋钮）")
    void dimensionsMustBePositive() {
        assertThrows(IllegalArgumentException.class,
                () -> new EmbeddingRequest(List.of("a"), 0, null));
        assertThrows(IllegalArgumentException.class,
                () -> new EmbeddingRequest(List.of("a"), -1, null));
        assertEquals(512, new EmbeddingRequest(List.of("a"), 512, null).dimensions());
    }

    @Test
    @DisplayName("编码格式只认 float / base64（大小写不敏感；空白按「方言缺省」）")
    void encodingFormatIsChecked() {
        assertEquals("base64", new EmbeddingRequest(List.of("a"), null, "BASE64").encodingFormat());
        assertEquals("float", new EmbeddingRequest(List.of("a"), null, "float").encodingFormat());
        assertTrue(new EmbeddingRequest(List.of("a"), null, "  ").encodingFormat() == null);

        assertThrows(IllegalArgumentException.class,
                () -> new EmbeddingRequest(List.of("a"), null, "xml"));
    }

    @Test
    @DisplayName("输入列表是不可变副本（调用方改了原数组也不影响请求）")
    void inputsAreCopied() {
        List<String> inputs = new ArrayList<>(List.of("a", "b"));
        EmbeddingRequest request = new EmbeddingRequest(inputs, null, null);

        inputs.add("c");

        assertEquals(2, request.size());
    }

    @Test
    @DisplayName("响应：空向量表 / 零维向量 / null 向量都要炸")
    void badVectorsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new EmbeddingResponse(null, null, "m"));
        assertThrows(IllegalArgumentException.class,
                () -> new EmbeddingResponse(List.of(), null, "m"));
        assertThrows(IllegalArgumentException.class,
                () -> new EmbeddingResponse(Arrays.asList((float[]) null), null, "m"));
        assertThrows(IllegalArgumentException.class,
                () -> new EmbeddingResponse(List.of(new float[0]), null, "m"));
    }

    @Test
    @DisplayName("响应：向量按内容相等（两个内容相同的响应判为相等）")
    void equalityIsByContent() {
        EmbeddingResponse left = new EmbeddingResponse(List.of(new float[]{1f, 2f}), null, "m");
        EmbeddingResponse right = new EmbeddingResponse(List.of(new float[]{1f, 2f}), null, "m");

        assertEquals(left, right);
        assertEquals(left.hashCode(), right.hashCode());
        assertFalse(left.equals(new EmbeddingResponse(List.of(new float[]{1f, 3f}), null, "m")));
    }

    @Test
    @DisplayName("响应：取出的向量是副本（调用方改了不污染响应）")
    void vectorsAreCopied() {
        EmbeddingResponse response = new EmbeddingResponse(List.of(new float[]{1f, 2f}), null, "m");

        float[] copy = response.vector(0);
        copy[0] = 99f;

        assertArrayEquals(new float[]{1f, 2f}, response.vector(0));
        assertEquals(2, response.dimension());
    }

    @Test
    @DisplayName("响应：用量口径与 chat 同源（不造 EmbeddingUsage）")
    void usageIsTheSharedOne() {
        Usage usage = new Usage(8, 0, 0, 8, null);
        EmbeddingResponse response = new EmbeddingResponse(List.of(new float[]{1f}), usage, "m");

        assertTrue(response.hasUsage());
        assertEquals(8, response.usage().promptTokens());
        assertEquals(8, response.usage().freshInput());
        assertEquals(0, response.usage().completionTokens());
        assertEquals(0, response.usage().partsSumDelta(), "用量各部分之和要自洽");
    }

    @Test
    @DisplayName("响应：不打印向量内容（几百个浮点数进日志没人读）")
    void toStringDoesNotDumpVectors() {
        String text = new EmbeddingResponse(List.of(new float[]{1f, 2f, 3f}), null, "m").toString();

        assertTrue(text.contains("3 维"), "要报维度: " + text);
        assertFalse(text.contains("1.0"), "不该回显向量内容: " + text);
    }
}
