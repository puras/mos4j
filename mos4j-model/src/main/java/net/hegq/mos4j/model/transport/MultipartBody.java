package net.hegq.mos4j.model.transport;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;

/**
 * multipart/form-data 的报文编码（RFC 7578 形状）。
 *
 * <p><b>为什么在传输层做，不在方言层做</b>：字节怎么拼、边界怎么定、CRLF 怎么放，
 * 每家方言都一样；散在各个适配器里就会拼出三种「差不多的」multipart，
 * 而 multipart 拼错的表现是「服务端说文件格式不对」——极难定位。
 *
 * <p><b>边界随机</b>：固定边界会和内容里的字符串撞上（撞上 = 报文被截断，
 * 服务端收到半截文件，报错还莫名其妙）。用随机十六进制串，并在
 * {@code Content-Type} 里带上（{@code multipart/form-data; boundary=…}）。
 */
public final class MultipartBody {

    private static final SecureRandom RANDOM = new SecureRandom();

    private MultipartBody() {
    }

    /**
     * 编码成请求体。
     *
     * @param parts 部件（不可为空；空列表编码成只有一个结束边界的空体）
     * @return 编码结果（体字节 + 边界 + Content-Type）
     */
    public static Encoded encode(List<MultipartPart> parts) {
        if (parts == null) {
            throw new IllegalArgumentException("llm: multipart 部件列表不能为空");
        }
        String boundary = randomBoundary();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            for (MultipartPart part : parts) {
                out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(disposition(part).getBytes(StandardCharsets.UTF_8));
                out.write("\r\n".getBytes(StandardCharsets.UTF_8));
                if (part.contentType() != null) {
                    out.write(("Content-Type: " + part.contentType() + "\r\n")
                            .getBytes(StandardCharsets.UTF_8));
                }
                out.write("\r\n".getBytes(StandardCharsets.UTF_8));
                out.write(part.content());
                out.write("\r\n".getBytes(StandardCharsets.UTF_8));
            }
            out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("llm: 编码 multipart 失败", e);
        }
        return new Encoded(out.toByteArray(), boundary, "multipart/form-data; boundary=" + boundary);
    }

    /**
     * {@code Content-Disposition} 头。
     *
     * <p>文件名里的引号与换行会被清掉——它们能把报文结构改掉
     * （一个带引号的文件名就能提前结束部件）。
     */
    private static String disposition(MultipartPart part) {
        StringBuilder header = new StringBuilder("Content-Disposition: form-data; name=\"")
                .append(sanitize(part.name())).append('"');
        if (part.fileName() != null) {
            header.append("; filename=\"").append(sanitize(part.fileName())).append('"');
        }
        return header.toString();
    }

    /** 清掉引号、反斜杠与控制字符。 */
    private static String sanitize(String value) {
        StringBuilder cleaned = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"' || c == '\\' || c == '\r' || c == '\n' || c < 0x20) {
                cleaned.append('_');
            } else {
                cleaned.append(c);
            }
        }
        return cleaned.toString();
    }

    /** 随机边界（32 位十六进制）。 */
    private static String randomBoundary() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        StringBuilder hex = new StringBuilder("----mos4j");
        for (byte b : bytes) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }

    /**
     * 编码结果。
     *
     * @param body        请求体字节
     * @param boundary    边界
     * @param contentType 整份报文的 {@code Content-Type}（含边界）
     */
    public record Encoded(byte[] body, String boundary, String contentType) {

        public Encoded {
            body = body.clone();
        }

        /** 请求体字节（副本）。 */
        @Override
        public byte[] body() {
            return body.clone();
        }
    }
}
