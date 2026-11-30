package net.hegq.mos4j.model;

/**
 * 产物落盘 SPI（<b>由宿主提供</b>）。
 *
 * <p><b>为什么框架不替宿主写盘</b>：沿用 T25.3 口径⑦——写盘是宿主的权限边界
 * （写哪、多久之后删、要不要加密、能不能进对象存储，全是宿主的策略）。
 * 框架只产 {@link Artifact.InMemory}，落盘这一步由宿主决定。
 *
 * <p><b>不做 SPI 的代价已经付过</b>：E10.10 里 chat 示例想演「产物」，
 * 只能编一个 4 字节假 PNG——那正是「示例假装能跑」的典型。
 *
 * <p><b>典型实现</b>：把字节写到宿主自己的目录（{@code target/}、临时目录、对象存储…），
 * 返回 {@link Artifact.OnDisk}（带位置与大小），让后续流程能引用它。
 */
@FunctionalInterface
public interface ArtifactSink {

    /**
     * 把产物存下来。
     *
     * @param artifact 产物（通常是 {@link Artifact.InMemory}；已经是 {@code OnDisk} 的可以原样返回）
     * @return 落盘后的产物引用（{@link Artifact.OnDisk}）
     */
    Artifact store(Artifact artifact);
}
