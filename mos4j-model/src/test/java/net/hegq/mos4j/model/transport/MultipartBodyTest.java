package net.hegq.mos4j.model.transport;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * multipart 报文编码的守护（RFC 7578 形状）。
 *
 * <p>multipart 拼错的表现是「服务端说文件格式不对」——极难定位，所以逐字段断言。
 */
class MultipartBodyTest {

    @Test
    @DisplayName("报文形状：边界 / CRLF / 头 / 空行 / 结束边界")
    void bodyFollowsTheWireShape() {
        MultipartBody.Encoded encoded = MultipartBody.encode(List.of(
                MultipartPart.text("model", "whisper-1"),
                MultipartPart.file("file", "ID3".getBytes(StandardCharsets.UTF_8), "a.mp3", "audio/mpeg")));

        String body = new String(encoded.body(), StandardCharsets.ISO_8859_1);
        String boundary = encoded.boundary();
        assertTrue(body.startsWith("--" + boundary + "\r\n"), body);
        assertTrue(body.contains("Content-Disposition: form-data; name=\"model\"\r\n"), body);
        assertTrue(body.contains("\r\n\r\nwhisper-1\r\n"), body);
        assertTrue(body.contains(
                "Content-Disposition: form-data; name=\"file\"; filename=\"a.mp3\"\r\n"
                        + "Content-Type: audio/mpeg\r\n\r\nID3\r\n"), body);
        assertTrue(body.endsWith("--" + boundary + "--\r\n"), body);
        assertEquals("multipart/form-data; boundary=" + boundary, encoded.contentType());
    }

    @Test
    @DisplayName("二进制内容不被编码破坏")
    void binaryContentSurvives() {
        byte[] binary = new byte[]{0x00, (byte) 0xFF, 0x7F, (byte) 0x80};
        MultipartBody.Encoded encoded = MultipartBody.encode(
                List.of(MultipartPart.file("file", binary, "a.bin", "application/octet-stream")));
        String body = new String(encoded.body(), StandardCharsets.ISO_8859_1);
        String expected = new String(binary, StandardCharsets.ISO_8859_1);
        assertTrue(body.contains(expected), "二进制原样出现");
    }

    @Test
    @DisplayName("文件名里的引号与换行被清掉（不然能改报文结构）")
    void fileNameIsSanitized() {
        MultipartBody.Encoded encoded = MultipartBody.encode(List.of(
                MultipartPart.file("file", "x".getBytes(StandardCharsets.UTF_8),
                        "a\"\r\nX-Injected: 1.mp3", "audio/mpeg")));
        String body = new String(encoded.body(), StandardCharsets.ISO_8859_1);
        assertFalse(body.contains("\r\nX-Injected"), "注入的头不能单独成行: " + body);
        assertTrue(body.contains("filename=\"a___X-Injected: 1.mp3\""), body);
        assertEquals(1, body.split("Content-Disposition", -1).length - 1, "只有一个部件头");
    }

    @Test
    @DisplayName("部件校验：字段名 / 内容不能为空")
    void partValidationFailsClosed() {
        assertThrows(IllegalArgumentException.class, () -> new MultipartPart(" ", new byte[1], null, null));
        assertThrows(IllegalArgumentException.class, () -> new MultipartPart("file", null, null, null));
        assertThrows(IllegalArgumentException.class, () -> MultipartPart.text("model", null));
    }

    @Test
    @DisplayName("字节不进日志")
    void partDoesNotEchoBytes() {
        MultipartPart part = MultipartPart.file("file", "机密".getBytes(StandardCharsets.UTF_8),
                "a.mp3", "audio/mpeg");
        assertFalse(part.toString().contains("机密"), part.toString());
        assertTrue(part.toString().contains("size="));
    }
}
