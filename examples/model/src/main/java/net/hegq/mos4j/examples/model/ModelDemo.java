package net.hegq.mos4j.examples.model;

import net.hegq.mos4j.model.assembly.ChatModels;
import net.hegq.mos4j.model.assembly.Protocol;
import net.hegq.mos4j.model.assembly.ProviderConfig;
import net.hegq.mos4j.model.chat.ChatModel;
import net.hegq.mos4j.model.chat.Request;

import java.util.Map;

/**
 * <p> Description:  </p>
 *
 * @author <a href="mailto:puras.he@gmail.com">Puras.He</a>
 * @project mos4j
 * @date 2026-11-25 17:12
 */
public class ModelDemo {
    static void main() throws Exception {
        ChatModel model = ChatModels.of(Protocol.OPENAI,
                ProviderConfig.of(
                        "sk-aAADDiH3bnkocuqAo9jefV8LIexkGyemlDMsDLpLBBPnb_EzDEybzNNH5GnHbnALrahOlwK8OJNccFiRgNIeqw",
                        "http://192.168.4.20/v1", "qwen3.8-27b"));

        var req = Request.ofUser("天为什么是蓝色的");
        var resp = model.chat(req);
        System.out.println(resp);
    }
}
