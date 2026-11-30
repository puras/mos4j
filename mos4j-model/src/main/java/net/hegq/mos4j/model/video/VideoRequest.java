package net.hegq.mos4j.model.video;

/**
 * 视频生成请求。
 *
 * @param prompt         提示词（非空白）
 * @param size           尺寸（可空 = 方言缺省，如 {@code 1280x720}）
 * @param durationSeconds 时长秒数（可空 = 方言缺省）
 */
public record VideoRequest(String prompt, String size, Integer durationSeconds) {

    /**
     * @param prompt          提示词（可空 / 空白 = 非法）
     * @param size            尺寸（可空 = 方言缺省）
     * @param durationSeconds 时长（可空 = 方言缺省；非正数 = 非法）
     */
    public VideoRequest {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("llm: 视频提示词不能为空");
        }
        size = size == null || size.isBlank() ? null : size;
        if (durationSeconds != null && durationSeconds <= 0) {
            throw new IllegalArgumentException("llm: 视频时长必须为正数");
        }
    }

    /** 只要提示词（其余走方言缺省）。 */
    public VideoRequest(String prompt) {
        this(prompt, null, null);
    }
}
