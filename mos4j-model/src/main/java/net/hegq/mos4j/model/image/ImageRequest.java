package net.hegq.mos4j.model.image;

/**
 * 图像生成请求。
 *
 * <p><b>只放「每家都有」的旋钮</b>：提示词与尺寸。各家独有的旋钮（参考图、风格、
 * 负面提示词…）不进契约——进了就得为每个方言发明私有参数容器，
 * 那正是「方言 × kind 全组合开适配器」想避免的事。
 *
 * @param prompt 提示词（非空白）
 * @param size   尺寸（可空 = 方言缺省，如 {@code 1024x1024}）
 */
public record ImageRequest(String prompt, String size) {

    /**
     * @param prompt 提示词（可空 / 空白 = 非法——空提示词生成的是噪声）
     * @param size   尺寸（可空 = 方言缺省；空白按缺省处理）
     */
    public ImageRequest {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("llm: 图像提示词不能为空");
        }
        size = size == null || size.isBlank() ? null : size;
    }

    /** 只要提示词（尺寸走方言缺省）。 */
    public ImageRequest(String prompt) {
        this(prompt, null);
    }
}
