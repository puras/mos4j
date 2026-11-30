package net.hegq.mos4j.model.catalog;

import net.hegq.mos4j.model.Model;
import net.hegq.mos4j.model.ModelKind;
import net.hegq.mos4j.model.chat.ChatModel;
import net.hegq.mos4j.model.embedding.EmbeddingModel;
import net.hegq.mos4j.model.embedding.EmbeddingRequest;
import net.hegq.mos4j.model.embedding.EmbeddingResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 按 kind 分表的注册表集合守护。
 *
 * <p>守三条：跨表一次只拿 {@link Model}；取表时类型对不上要炸；缺 kind 要炸。
 */
class ModelRegistriesTest {

    /** 只会重复一句话的 chat 模型。 */
    private static class FakeChat implements ChatModel {
        @Override
        public String provider() {
            return "fake-chat";
        }

        @Override
        public net.hegq.mos4j.model.chat.Response chat(net.hegq.mos4j.model.chat.Request request) {
            throw new UnsupportedOperationException("测试桩不真聊");
        }

        @Override
        public net.hegq.mos4j.model.chat.Response chat(net.hegq.mos4j.model.chat.Request request,
                                                       net.hegq.mos4j.core.CancellationToken cancellation) {
            throw new UnsupportedOperationException("测试桩不真聊");
        }

        @Override
        public net.hegq.mos4j.model.chat.Response chatStream(
                net.hegq.mos4j.model.chat.Request request,
                net.hegq.mos4j.model.chat.StreamEmitter emitter) {
            throw new UnsupportedOperationException("测试桩不真聊");
        }

        @Override
        public net.hegq.mos4j.model.chat.Response chatStream(
                net.hegq.mos4j.model.chat.Request request,
                net.hegq.mos4j.model.chat.StreamEmitter emitter,
                net.hegq.mos4j.core.CancellationToken cancellation) {
            throw new UnsupportedOperationException("测试桩不真聊");
        }

        @Override
        public java.util.Set<net.hegq.mos4j.model.chat.Capability> capabilities() {
            return java.util.Set.of();
        }
    }

    /** 只回一条固定向量的 embedding 模型。 */
    private static class FakeEmbedding implements EmbeddingModel {
        @Override
        public String provider() {
            return "fake-embedding";
        }

        @Override
        public EmbeddingResponse embed(EmbeddingRequest request,
                                       net.hegq.mos4j.core.CancellationToken cancellation) {
            float[][] vectors = new float[request.size()][];
            for (int i = 0; i < vectors.length; i++) {
                vectors[i] = new float[]{i, i};
            }
            return new EmbeddingResponse(List.of(vectors), null, "fake-embed");
        }
    }

    private static ModelRegistry<ChatModel> chatRegistry() {
        ModelRegistry<ChatModel> registry = new ModelRegistry<>();
        registry.register("openai", config -> new FakeChat());
        registry.register("anthropic", config -> new FakeChat());
        return registry;
    }

    private static ModelRegistry<EmbeddingModel> embeddingRegistry() {
        ModelRegistry<EmbeddingModel> registry = new ModelRegistry<>();
        registry.register("openai", config -> new FakeEmbedding());
        registry.register("cohere", config -> new FakeEmbedding());
        return registry;
    }

    @Test
    @DisplayName("按 kind 分表：两张表各自的名字互不可见")
    void tablesAreSeparateByKind() {
        ModelRegistries registries = new ModelRegistries();
        registries.put(ModelKind.CHAT, ChatModel.class, chatRegistry());
        registries.put(ModelKind.EMBEDDING, EmbeddingModel.class, embeddingRegistry());

        assertEquals(List.of("anthropic", "openai"),
                registries.registry(ModelKind.CHAT, ChatModel.class).names(),
                "chat 表里不该出现 embedding 专有的名字");
        assertEquals(List.of("cohere", "openai"),
                registries.registry(ModelKind.EMBEDDING, EmbeddingModel.class).names(),
                "embedding 表里不该出现 chat 专有的名字");
        assertEquals(List.of(ModelKind.CHAT, ModelKind.EMBEDDING), registries.kinds());
    }

    @Test
    @DisplayName("跨表创建只给 Model（要具体类型就按 kind 取回有类型的那张表）")
    void crossTableCreationYieldsModel() throws Exception {
        ModelRegistries registries = new ModelRegistries();
        registries.put(ModelKind.CHAT, ChatModel.class, chatRegistry());
        registries.put(ModelKind.EMBEDDING, EmbeddingModel.class, embeddingRegistry());

        Model model = registries.create(ModelKind.EMBEDDING, "cohere", Map.of());

        assertInstanceOf(EmbeddingModel.class, model);
        assertEquals("fake-embedding", model.provider());
    }

    @Test
    @DisplayName("取表时类型对不上要炸（别把 chat 表当 embedding 表用）")
    void aMismatchedTypeFailsClosed() {
        ModelRegistries registries = new ModelRegistries();
        registries.put(ModelKind.CHAT, ChatModel.class, chatRegistry());

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> registries.registry(ModelKind.CHAT, EmbeddingModel.class));

        assertTrue(error.getMessage().contains("CHAT"), "报错要说清是哪个 kind");
    }

    @Test
    @DisplayName("缺 kind 要炸，并列出已装的 kind")
    void aMissingKindFailsClosed() {
        ModelRegistries registries = new ModelRegistries();
        registries.put(ModelKind.CHAT, ChatModel.class, chatRegistry());

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> registries.registry(ModelKind.RERANK, Object.class));

        assertTrue(error.getMessage().contains("CHAT"), "报错要列出已装的 kind");
    }

    @Test
    @DisplayName("装的类型必须是 Model 的子类型")
    void onlyModelSubtypesCanBeRegistered() {
        ModelRegistries registries = new ModelRegistries();

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> registries.put(ModelKind.CHAT, String.class, new ModelRegistry<String>()));

        assertTrue(error.getMessage().contains("Model"), "报错要说明类型约束");
    }

    @Test
    @DisplayName("空 kind / 空类型 / 空表都要炸")
    void emptyArgumentsAreRejected() {
        ModelRegistries registries = new ModelRegistries();

        assertThrows(IllegalArgumentException.class,
                () -> registries.put(null, ChatModel.class, chatRegistry()));
        assertThrows(IllegalArgumentException.class,
                () -> registries.put(ModelKind.CHAT, null, chatRegistry()));
        assertThrows(IllegalArgumentException.class,
                () -> registries.put(ModelKind.CHAT, ChatModel.class, null));
        assertFalse(registries.contains(ModelKind.CHAT));
    }
}
