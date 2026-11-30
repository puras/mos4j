package net.hegq.mos4j.model;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * 模型输入的二进制来源（与 {@link Artifact} 对偶：{@code Artifact} 是产物出去的方向，
 * {@code Source} 是原料进来的方向）。
 *
 * <p><b>为什么音频 / 视频 / PDF 不能塞进 {@code ContentPart}</b>：base64 进消息体有三个后果——
 * 内存翻倍（编码后体积 +33%��还要留一份原文）、审计日志没法序列化（一句会话日志几兆）、
 * 而且二进制可能带凭据（跟着 prompt 去别的厂商）。所以「原料」走独立的类型。
 *
 * <p><b>三种形态，用类型区分</b>（而不是用空值区分）：
 * <ul>
 *   <li>{@link InMemory} —— 内容已经在内存里；</li>
 *   <li>{@link OnPath} —— 宿主递进来一个文件路径；</li>
 *   <li>{@link OnUrl} —— 宿主递进来一个远端地址。</li>
 * </ul>
 *
 * <p><b>「框架不读宿主文件系统」怎么落地</b>：框架不会自己去找文件（不扫目录、不读配置、
 * 不猜路径）；{@link OnPath} 里的路径必须是宿主<b>显式递进来</b>的——沙箱与写前观察门在
 * {@code mos4j-tool} 那一层，模型层只负责「读你给的那个文件」。
 *
 * <p><b>URL 形态不提供字节</b>：{@link #readAll()} 在 {@link OnUrl} 上直接拒绝——
 * 「替宿主去下载一个 URL」会把模型层变成一个能任意出网的客户端（SSRF 表面），
 * 而且下载回来的东西没人校验。需要 URL 的协议（如图片编辑按 URL 入参）走协议自己的字段，
 * 不走这条路径。
 *
 * <p><b>不把字节打进日志</b>：{@link InMemory} 的 {@code toString()} 只报类型与长度。
 */
public sealed interface Source permits Source.InMemory, Source.OnPath, Source.OnUrl {

    /** 媒体类型（如 {@code audio/wav}、{@code application/pdf}）。 */
    String mediaType();

    /**
     * 物化成字节（上传用）。
     *
     * @return 内容字节
     * @throws UnsupportedOperationException {@link OnUrl} 形态（下载是宿主的权限边界）
     */
    byte[] readAll();

    /**
     * 内存中的原料（内容已经在宿主手里）。
     *
     * @param content   内容字节（构造时防御性复制）
     * @param mediaType 媒体类型
     */
    record InMemory(byte[] content, String mediaType) implements Source {

        /**
         * @param content   内容字节（可空 / 空 = 非法——空原料发出去只会被服务端拒）
         * @param mediaType 媒体类型（可空 / 空白 = 非法）
         */
        public InMemory {
            if (content == null || content.length == 0) {
                throw new IllegalArgumentException("llm: 内存原料没有内容");
            }
            content = content.clone();
            mediaType = requireMediaType(mediaType);
        }

        @Override
        public byte[] readAll() {
            return content.clone();
        }

        /** 字节数（不拷内容）。 */
        public long size() {
            return content.length;
        }

        /** 内容不进日志：只报类型与长度。 */
        @Override
        public String toString() {
            return "Source.InMemory[mediaType=" + mediaType + ", size=" + content.length + "]";
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            return other instanceof InMemory that
                    && java.util.Arrays.equals(content, that.content)
                    && mediaType.equals(that.mediaType);
        }

        @Override
        public int hashCode() {
            return 31 * java.util.Arrays.hashCode(content) + mediaType.hashCode();
        }
    }

    /**
     * 宿主递进来的文件路径。
     *
     * @param path      文件路径（宿主显式递入）
     * @param mediaType 媒体类型
     */
    record OnPath(Path path, String mediaType) implements Source {

        /**
         * @param path      文件路径（可空 = 非法）
         * @param mediaType 媒体类型（可空 / 空白 = 非法）
         */
        public OnPath {
            path = Objects.requireNonNull(path, "llm: 文件原料没有路径");
            mediaType = requireMediaType(mediaType);
        }

        @Override
        public byte[] readAll() {
            try {
                return Files.readAllBytes(path);
            } catch (IOException e) {
                throw new UncheckedIOException("llm: 读不到原料文件: " + path, e);
            }
        }

        /** 文件名（宿主拼产物名时用）。 */
        public String fileName() {
            Path name = path.getFileName();
            return name == null ? path.toString() : name.toString();
        }

        @Override
        public String toString() {
            return "Source.OnPath[mediaType=" + mediaType + ", path=" + path + "]";
        }
    }

    /**
     * 宿主递进来的远端地址。
     *
     * @param url       远端地址
     * @param mediaType 媒体类型
     */
    record OnUrl(URI url, String mediaType) implements Source {

        /**
         * @param url       远端地址（可空 = 非法）
         * @param mediaType 媒体类型（可空 / 空白 = 非法）
         */
        public OnUrl {
            url = Objects.requireNonNull(url, "llm: URL 原料没有地址");
            mediaType = requireMediaType(mediaType);
        }

        /**
         * URL 形态不给字节：替宿主下载是宿主的权限边界（也是 SSRF 表面）。
         *
         * @throws UnsupportedOperationException 永远
         */
        @Override
        public byte[] readAll() {
            throw new UnsupportedOperationException(
                    "llm: URL 形态不提供字节（下载是宿主的权限边界）；"
                            + "需要上传字节的端点请宿主先下载成 InMemory / OnPath");
        }

        @Override
        public String toString() {
            return "Source.OnUrl[mediaType=" + mediaType + ", url=" + url + "]";
        }
    }

    /** 媒体类型校验（空 = 非法——原料没有类型，服务端只能猜）。 */
    private static String requireMediaType(String mediaType) {
        if (mediaType == null || mediaType.isBlank()) {
            throw new IllegalArgumentException("llm: 原料没有媒体类型");
        }
        return mediaType;
    }
}
