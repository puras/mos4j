package net.hegq.mos4j.model;

import net.hegq.mos4j.model.chat.ChatModel;
import net.hegq.mos4j.model.embedding.EmbeddingModel;
import net.hegq.mos4j.model.rerank.RerankModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Model} 的形状守护：它只能有 {@code provider()} 一个方法。
 *
 * <p><b>为什么这条要写成反射断言</b>：薄接口的「薄」不是靠约定维持的，是靠「有人盯着」。
 * 日后有人为了方便加一句 {@code Object call(Object)} 或者 {@code capabilities()}，
 * 编译不会报错、测试也不会红——直到某天所有调用方都在强转，问题才浮出来。
 * 这里把「只有一个方法」变成一条会红的断言。
 */
class ModelContractTest {

    @Test
    @DisplayName("Model 上只有 provider() 一个方法（反射断言：加第二样东西就会红）")
    void modelHasOnlyProvider() {
        Method[] declared = Model.class.getDeclaredMethods();

        assertEquals(1, declared.length,
                "Model 只允许有 provider() 一个方法；现在有: "
                        + Arrays.stream(declared).map(Method::getName).toList());
        assertEquals("provider", declared[0].getName());
        assertEquals(String.class, declared[0].getReturnType());
        assertEquals(0, declared[0].getParameterCount());
    }

    @Test
    @DisplayName("各族契约都挂在 Model 之下（跨族只多问一句「跟谁说话」）")
    void everyFamilyExtendsModel() {
        assertTrue(Model.class.isAssignableFrom(ChatModel.class), "chat 是 Model 的一种");
        assertTrue(Model.class.isAssignableFrom(EmbeddingModel.class), "embedding 是 Model 的一种");
        assertTrue(Model.class.isAssignableFrom(RerankModel.class), "rerank 是 Model 的一种");
    }

    @Test
    @DisplayName("宿主自带的模型没有协议概念：缺省报自己的类名（如实说明，不假装是哪家）")
    void theDefaultProviderIsTheClassName() {
        Model host = new HostModel();

        assertEquals("HostModel", host.provider());
        assertEquals(host.getClass().getSimpleName(), host.provider(),
                "缺省实现就是自己的类名");
    }

    /** 宿主自带的模型（没有协议概念）。 */
    private static class HostModel implements Model {
    }

    @Test
    @DisplayName("kind 是枚举里的一项（族与 kind 一一对应，不靠字符串猜）")
    void kindsAreAnEnum() {
        List<String> kinds = Arrays.stream(ModelKind.values()).map(Enum::name).toList();

        assertTrue(kinds.containsAll(List.of("CHAT", "EMBEDDING", "RERANK")),
                "至少要有 chat / embedding / rerank 三族；现在: " + kinds);
    }
}
