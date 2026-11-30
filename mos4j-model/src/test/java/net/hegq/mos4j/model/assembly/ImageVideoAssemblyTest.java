package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;
import net.hegq.mos4j.model.image.ImageModel;
import net.hegq.mos4j.model.protocol.dashscope.image.DashScopeImageModel;
import net.hegq.mos4j.model.protocol.dashscope.video.DashScopeVideoModel;
import net.hegq.mos4j.model.video.VideoModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T29.3 图像 / 视频两族的装配与矩阵守护。
 *
 * <p><b>矩阵是装配真源</b>：未支持的组合必须在装配期 fail-closed，而不是运行时 404。
 */
class ImageVideoAssemblyTest {

    @Test
    @DisplayName("矩阵：只有百炼原生开了图像与视频两格")
    void matrixCoversTheNewKinds() {
        assertTrue(ModelSupport.supports("dashscope", ModelKind.IMAGE));
        assertTrue(ModelSupport.supports("dashscope", ModelKind.VIDEO));
        assertTrue(!ModelSupport.supports("openai", ModelKind.IMAGE));
        assertTrue(!ModelSupport.supports("anthropic", ModelKind.VIDEO));
        assertEquals(List.of("dashscope"), ImageModels.standardRegistry().names());
        assertEquals(List.of("dashscope"), VideoModels.standardRegistry().names());
    }

    @Test
    @DisplayName("装配：宿主给了模型名就用宿主给的；不给就 fail-closed")
    void assemblyUsesTheHostModelName() {
        ImageModel image = ImageModels.of("dashscope", new ProviderConfig("k", null, "my-image"));
        assertEquals("my-image", ((DashScopeImageModel) image).model());

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> VideoModels.of("dashscope", new ProviderConfig("k", null, null)));
        assertTrue(error.getMessage().contains("模型名"), error.getMessage());
    }

    @Test
    @DisplayName("装配：提供方 id 是方言 id（与注册表名字同源）")
    void providerIdMatchesTheDialect() {
        assertEquals("dashscope",
                ImageModels.of("dashscope", new ProviderConfig("k", null, "m")).provider());
        assertEquals("dashscope",
                VideoModels.of("dashscope", new ProviderConfig("k", null, "m")).provider());
    }

    @Test
    @DisplayName("装配：不支持的组合 fail-closed，并列出矩阵")
    void unsupportedCombinationFailsClosed() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ImageModels.of("openai", new ProviderConfig("k", null, null)));
        assertTrue(error.getMessage().contains("矩阵"), error.getMessage());
        assertTrue(error.getMessage().contains("dashscope"), error.getMessage());
    }

    @Test
    @DisplayName("装配：未知方言 fail-closed")
    void unknownDialectFailsClosed() {
        assertThrows(IllegalArgumentException.class,
                () -> VideoModels.of("llama.cpp", new ProviderConfig("k", null, null)));
    }

    @Test
    @DisplayName("注册表：按名字能装配出裸模型")
    void registryCreatesModels() throws Exception {
        ImageModel image = ImageModels.standardRegistry().create("dashscope", Map.of("model", "m-x"));
        assertEquals("dashscope", image.provider());
        VideoModel video = VideoModels.standardRegistry().create("dashscope", Map.of("model", "m-y"));
        assertEquals("dashscope", video.provider());
    }
}
