package net.hegq.mos4j.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Source} 的守护：三种形态各自路径 + 校验 + 「字节不进日志」。
 */
class SourceTest {

    @Test
    @DisplayName("内存形态：防御性复制，内容改了原对象不动")
    void inMemoryCopiesContent() {
        byte[] content = "音频".getBytes(StandardCharsets.UTF_8);
        Source.InMemory source = new Source.InMemory(content, "audio/wav");

        content[0] = 'X';

        assertEquals("音频", new String(source.readAll(), StandardCharsets.UTF_8));
        assertEquals(6, source.size());
    }

    @Test
    @DisplayName("路径形态：读宿主显式递进来的文件")
    void onPathReadsTheGivenFile() throws Exception {
        Path file = Path.of("target/source-test/audio.wav");
        Files.createDirectories(file.getParent());
        Files.write(file, "WAVE".getBytes(StandardCharsets.UTF_8));
        try {
            Source.OnPath source = new Source.OnPath(file, "audio/wav");
            assertArrayEquals("WAVE".getBytes(StandardCharsets.UTF_8), source.readAll());
            assertEquals("audio.wav", source.fileName());
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    @DisplayName("URL 形态：不给字节（下载是宿主的权限边界）")
    void onUrlRefusesToMaterialize() {
        Source.OnUrl source = new Source.OnUrl(URI.create("https://example.com/a.wav"), "audio/wav");
        UnsupportedOperationException error = assertThrows(UnsupportedOperationException.class, source::readAll);
        assertTrue(error.getMessage().contains("宿主"), "要说清是谁的权限边界: " + error.getMessage());
    }

    @Test
    @DisplayName("空内容 / 空媒体类型 fail-closed")
    void invalidInputFailsClosed() {
        assertThrows(IllegalArgumentException.class,
                () -> new Source.InMemory(new byte[0], "audio/wav"));
        assertThrows(IllegalArgumentException.class,
                () -> new Source.InMemory("x".getBytes(StandardCharsets.UTF_8), "  "));
        assertThrows(NullPointerException.class,
                () -> new Source.OnPath(null, "audio/wav"));
        assertThrows(IllegalArgumentException.class,
                () -> new Source.OnUrl(URI.create("https://example.com/a.wav"), null));
    }

    @Test
    @DisplayName("大对象不进日志：只报类型与长度")
    void bytesNeverReachTheLog() {
        Source.InMemory source = new Source.InMemory("机密音频内容".getBytes(StandardCharsets.UTF_8), "audio/wav");
        String text = source.toString();
        assertFalse(text.contains("机密音频内容"), "日志里不能有字节: " + text);
        assertTrue(text.contains("audio/wav"));
        assertTrue(text.contains("size="));
    }

    @Test
    @DisplayName("产物也不回显字节（Artifact 与 Source 同一口径）")
    void artifactAlsoHidesBytes() {
        Artifact.InMemory artifact = new Artifact.InMemory(
                "机密产物内容".getBytes(StandardCharsets.UTF_8), "image/png", "a.png");
        assertFalse(artifact.toString().contains("机密产物内容"), artifact.toString());
        assertTrue(artifact.toString().contains("image/png"));
    }
}
