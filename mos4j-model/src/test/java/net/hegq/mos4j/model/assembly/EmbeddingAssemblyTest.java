package net.hegq.mos4j.model.assembly;

import net.hegq.mos4j.model.ModelKind;
import net.hegq.mos4j.model.catalog.ModelRegistry;
import net.hegq.mos4j.model.embedding.EmbeddingModel;
import net.hegq.mos4j.model.protocol.openai.embedding.OpenAiEmbeddingModel;
import net.hegq.mos4j.model.rerank.RerankModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * embedding / rerank 装配面的守护。
 *
 * <p>守两件：<b>未支持的组合在装配期就炸</b>（不是运行时 404），
 * <b>注册表里只出现真做了适配器的方言</b>。
 */
class EmbeddingAssemblyTest {

    @Test
    @DisplayName("openai × embedding 能装配（模型名缺省取协议缺省）")
    void openAiEmbeddingIsAssembled() {
        EmbeddingModel model = EmbeddingModels.of(Protocol.OPENAI,
                new ProviderConfig("key", "http://127.0.0.1:1/v1", null));

        assertEquals("openai", model.provider());
        assertEquals("text-embedding-3-small", ((OpenAiEmbeddingModel) model).model());
    }

    @Test
    @DisplayName("宿主给了模型名就用宿主的")
    void anExplicitModelNameWins() {
        OpenAiEmbeddingModel model = EmbeddingModels.ofOpenAI(
                new ProviderConfig("key", "http://127.0.0.1:1/v1", "bge-m3"));

        assertEquals("bge-m3", model.model());
    }

    @Test
    @DisplayName("未支持的方言 × kind 在装配期 fail-closed，并列出矩阵")
    void anUnsupportedDialectFailsClosed() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> EmbeddingModels.of(Protocol.GEMINI, null));

        assertTrue(error.getMessage().contains("gemini"), "报错要说清是哪个方言: " + error.getMessage());
        assertTrue(error.getMessage().contains("矩阵"), "报错要带矩阵: " + error.getMessage());
    }

    @Test
    @DisplayName("embedding 标准注册表：只登记真做了适配器的方言")
    void theEmbeddingRegistryOnlyHasRealDialects() throws Exception {
        ModelRegistry<EmbeddingModel> registry = EmbeddingModels.standardRegistry();

        assertEquals(List.of("openai"), registry.names());
        EmbeddingModel model = registry.create("openai",
                Map.of(ProviderConfig.KEY_API_KEY, "key",
                        ProviderConfig.KEY_BASE_URL, "http://127.0.0.1:1/v1",
                        ProviderConfig.KEY_MODEL, "text-embedding-3-small"));
        assertInstanceOf(EmbeddingModel.class, model);
    }

    @Test
    @DisplayName("rerank 走 Cohere 风格方言（它没有 chat 面，不在 Protocol 枚举里）")
    void rerankIsAssembledByDialectId() {
        RerankModel model = RerankModels.of(ModelSupport.COHERE,
                new ProviderConfig("key", "https://api.cohere.com/v2", "rerank-v3.5"));

        assertEquals("cohere", model.provider());
    }

    @Test
    @DisplayName("没有 rerank 面的方言 fail-closed")
    void aDialectWithoutRerankFailsClosed() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> RerankModels.of("gemini", null));

        assertTrue(error.getMessage().contains("gemini"), "报错要说清是哪个方言: " + error.getMessage());
        assertTrue(error.getMessage().contains("矩阵"), "报错要带矩阵: " + error.getMessage());
    }

    @Test
    @DisplayName("rerank 标准注册表：只有 cohere 一格")
    void theRerankRegistryHasOneDialect() throws Exception {
        ModelRegistry<RerankModel> registry = RerankModels.standardRegistry();

        assertEquals(List.of("cohere"), registry.names());
        assertTrue(registry.contains("cohere"));
    }

    @Test
    @DisplayName("矩阵与装配面一致：矩阵里有的方言，装配面就装得出来")
    void theAssemblySurfaceMatchesTheMatrix() {
        for (String dialect : ModelSupport.dialects(ModelKind.EMBEDDING)) {
            assertTrue(EmbeddingModels.standardRegistry().contains(dialect),
                    "矩阵说 " + dialect + " 支持 embedding，装配面却没有");
        }
        for (String dialect : ModelSupport.dialects(ModelKind.RERANK)) {
            assertTrue(RerankModels.standardRegistry().contains(dialect),
                    "矩阵说 " + dialect + " 支持 rerank，装配面却没有");
        }
    }
}
