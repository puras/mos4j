# 发布收口（MoS4J）

> **状态**：发布配置**部分就绪**——`release` profile 已配好**源码附件 / javadoc 附件 / GPG 签名**，
> `internal-publish` profile 已配好**内部私服的 `distributionManagement`**（地址 = 公司 jyjt Nexus 3，
> 两个仓库 `jyjt-releases` / `jyjt-snapshots` 已作为默认值写进 properties，仍可用 `-D` 覆盖），
> POM 已补 **`<scm>`** 与 **`<licenses>`**（MIT，2026-11-07 用户拍板）；
> **仍缺**：**私服账号**（环境属人，不入库）、**人工评审签字**、**Seatbelt 真机验收**。
> **Maven Central 暂缓**（2026-11-07 用户裁决：先发内部私服）——因此不写 OSSRH / Central Portal 的插件与地址。
> 本文是**发布前的清单与步骤**，不是「已经发布过」的记录。
> **版本号的唯一真源是父 POM 的 `<version>`**（`net.hegq:mos4j:0.1.0-SNAPSHOT`）；
> `net.hegq.mos4j.core.Version.VERSION` 是它的对外投影，由 `VersionTest` 机械对齐。

## 1. 发布物清单

| 模块 | 是否发布 | 说明 |
|---|---|---|
| `mos4j`（父 POM） | ✅ | 依赖管理 + 插件配置 |
| `mos4j-core` … `mos4j-agent`（6 个） | ✅ | SDK 本体，是发布主体 |
| `mos4j-spring-boot-starter` | ✅（按需 profile） | Spring Boot 薄封装；构建用 `-Pstarter` |
| `mos4j-examples`（9 个模块：8 个示例 + `testkit`） | ✅（`examples` profile） | 示例集；构建用 `-Pexamples`（MCP 示例再叠 `-Pexamples,mcp`） |

> 按需模块**不进默认 reactor**，但**要发布**：宿主用不用由它决定，坐标必须能解析到。
> 三个 profile 都要构建（`verify` 一次不够，`deploy` 要把 `starter` / `examples` / `examples,mcp` 三套产物都推上去）。

## 2. 版本策略

- 语义化版本：`MAJOR.MINOR.PATCH`；预发布用 `-SNAPSHOT`（当前 `0.1.0-SNAPSHOT`）。
- **改版本号的地方只有两处**：父 POM `<version>` 与 `mos4j-core` 的 `Version.VERSION`。
  漏改后者 → `VersionTest.theVersionMatchesTheParentPom` 变红（发布前必过）。
- **不把构建时间写进版本号**：同样的代码必须得到同样的版本号（可复现构建）。

## 3. 发布前必须过的机械门（全部实跑，不看「应该没问题」）

```bash
# 1) 四套 reactor（默认 / starter / examples / examples+mcp）
MAVEN_USER_HOME=$PWD/.m2repo ./mvnw -Dmaven.repo.local=.m2repo -B clean verify
MAVEN_USER_HOME=$PWD/.m2repo ./mvnw -Dmaven.repo.local=.m2repo -B -Pstarter clean verify
MAVEN_USER_HOME=$PWD/.m2repo ./mvnw -Dmaven.repo.local=.m2repo -B -Pexamples clean verify
MAVEN_USER_HOME=$PWD/.m2repo ./mvnw -Dmaven.repo.local=.m2repo -B -Pexamples,mcp clean verify

# 2) 依赖纪律：6 个 SDK 模块「声明即使用」
MAVEN_USER_HOME=$PWD/.m2repo ./mvnw -Dmaven.repo.local=.m2repo -B -am \
  -pl mos4j-core,mos4j-model,mos4j-runtime,mos4j-tool,mos4j-session,mos4j-agent \
  dependency:analyze -Dmdep.analyze.failOnWarning=true

# 3) 源码纪律：SDK 模块禁 Spring / 禁 java.util.regex（6 个模块，main + test）
! grep -rn "import org.springframework" --include="*.java" mos4j-*/src/main mos4j-*/src/test
! grep -rn "import java.util.regex"   --include="*.java" mos4j-*/src/main mos4j-*/src/test

# 4) 冻结清单：81 条 / 72 名 / 名字集合摘要 ee43c9dd…（由 FieldNameContractTest 守）
```

**当前基线**（2026-11-30 取消缺省模型名——模型名改为装配必填——后实跑）：默认 reactor **1168 通过 / 0 失败 / 0 错误 / 7 跳过**（六模块）；
`-Pstarter` **1193 / 7**；`-Pexamples` **1247 / 7**；`-Pexamples,mcp` **1250 / 7**。
（MCP 接入已并入 `mos4j-tool`，进入默认 reactor；examples 自身分别为 79 与 82 条。）

## 4. 还缺什么（发布配置的缺口，需要人拍板）

| 缺口 | 现状 | 补法 | 谁来做 |
|---|---|---|---|
| **许可证** | ✅ **已定并落地**（2026-11-07 用户拍板 **MIT**）：仓库根的 `LICENSE` + POM `<licenses>` 元数据 | — | — |
| **发布通道** | ✅ **已定并落地**（2026-11-07 用户裁决：**先发内部私服**，Maven Central 暂缓）；`internal-publish` profile 已配 `distributionManagement`，默认指向公司 jyjt Nexus：`jyjt-releases` = `http://192.168.0.19:9903/repository/jyjt-releases/`、`jyjt-snapshots` = `http://192.168.0.19:9903/repository/jyjt-snapshots/`（两个独立仓库；Maven 按版本号后缀自动选，= Gradle 的 `releasesOnly()` / `snapshotsOnly()`）。换环境用 `-Dmos4j.distribution.releaseUrl=… -Dmos4j.distribution.snapshotUrl=…` 覆盖 | 已就绪 | — |
| **私服凭证** | 走 `~/.m2/settings.xml` 的 `<servers>`（**不入库**）；`<server>` 的 `id` 必须与仓库 id 逐字一致：**`jyjt-releases`** / **`jyjt-snapshots`**（Maven 只按 id 找凭证，`distributionManagement` 里写不了用户名密码） | 需人提供账号 / token | 需人提供 |
| SCM 元数据 | ✅ **已补**（`<scm>`：git + ssh + 网页地址） | — | — |
| 源码 / javadoc 附件 | ✅ **已配**（`release` profile：`maven-source-plugin` 3.3.1 + `maven-javadoc-plugin` 3.6.3，`doclint=none`） | 发布前人扫一眼生成的 javadoc | — |
| GPG 签名 | ✅ **已配**（`release` profile：`maven-gpg-plugin` 3.2.4），但**需要本机有 gpg 与密钥** | 密钥**不入库**（环境属人）；私服不校验签名时可 `-Dgpg.skip=true` | 需人提供密钥（或决定跳过） |
| 人工评审签字 | `REVIEW-SHEET.md` 仍有 **111 条待签** | 评审人逐行勾 | **必须是人做** |
| Seatbelt 强制效果真机验收 | 本机 `sandbox_apply: Operation not permitted`（7 条跳过里含它） | 在允许 `sandbox-exec` 的 macOS 上跑 `tools/seatbelt-acceptance/` | **必须是人做（换环境）** |

> 上面「需人提供」的（密钥 / 账号）**不写死在仓库里**：凭证属环境，属人，不属代码。
> 私服**地址**已入 POM（内网客观事实，同 `<scm>` 的处理方式）；要换地址用 `-D` 覆盖，改仓库不如改命令行。
> `release` 与 `internal-publish` 两个 profile **默认都不激活** → 默认构建零影响（附件与签名只在发布时生成）。

## 5. 发布步骤（发内部私服）

```bash
# 0) 一次性准备（环境侧，不入库）：
#    ~/.m2/settings.xml 里配 <server>，id 必须与 POM 里的仓库 id 逐字一致（jyjt-releases / jyjt-snapshots）：
#      <settings>
#        <servers>
#          <server>
#            <id>jyjt-releases</id>
#            <username>…</username>
#            <password>…</password>
#          </server>
#          <server>
#            <id>jyjt-snapshots</id>
#            <username>…</username>
#            <password>…</password>
#          </server>
#        </servers>
#      </settings>
#    对应 Gradle 侧的 jyjtReleasesUsername/Password 与 jyjtSnapshotsUsername/Password 两套凭据。

# 1) 定版本：改父 POM <version> 与 Version.VERSION（两处都要改，测试会替你抓漏）
# 2) 四套 profile 跑一次 verify（门全绿）
# 3) 带签名与源码附件发布（release 管附件/签名，internal-publish 管上传地址，两个 profile 正交；
#    地址有默认值，不用再传 -D）
MAVEN_USER_HOME=$PWD/.m2repo ./mvnw -Dmaven.repo.local=.m2repo -B \
  -Prelease,internal-publish \
  clean deploy
MAVEN_USER_HOME=$PWD/.m2repo ./mvnw -Dmaven.repo.local=.m2repo -B \
  -Prelease,internal-publish -Pstarter \
  clean deploy
MAVEN_USER_HOME=$PWD/.m2repo ./mvnw -Dmaven.repo.local=.m2repo -B \
  -Prelease,internal-publish -Pexamples \
  clean deploy
MAVEN_USER_HOME=$PWD/.m2repo ./mvnw -Dmaven.repo.local=.m2repo -B \
  -Prelease,internal-publish -Pexamples,mcp \
  clean deploy
# 4) 用空项目验证可解析（把 -Dartifact 的版本换成实际发布的版本）：
#    mvn dependency:get -Dartifact=net.hegq:mos4j-agent:0.1.0
```

> **地址与协议**：`mos4j.distribution.releaseUrl` / `snapshotUrl` 在父 POM 里有默认值（公司 jyjt Nexus），
> 换环境时用 `-D` 覆盖即可，仓库 id 同理（`-Dmos4j.distribution.releaseRepoId=…`）。
> 地址是 **http**：Gradle 那边的 `allowInsecureProtocol = true` 在 Maven **没有对应开关**（部署不做协议限制），
> 不必也不要在 POM 里加类似属性。
> **下游消费**：本项目 POM **故意不声明 `<repositories>`**（与 Gradle 只配 `publishing.repositories` 一致）；
> 要用 MoS4J 的宿主在自己的 `settings.xml` 里加 profile，否则 3.8.1+ 的 `maven-default-http-blocker`
> （`mirrorOf=external:http:*`）会拦掉这个 http 仓库：
> `<profile><id>jyjt</id><repositories><repository><id>jyjt-releases</id><url>http://192.168.0.19:9903/repository/jyjt-releases/</url></repository></repositories></profile>`
> 并用 `<activeProfiles>` 激活（或加 `<mirror><mirrorOf>external:http:*</mirrorOf><blocked>false</blocked>` 放行）。
> **签名**：`maven-gpg-plugin` 需要本机 `gpg` 与密钥（密钥不入库）；私服不校验签名时加 `-Dgpg.skip=true`。
> **Maven Central 暂缓**：若日后要发 Central，需重新核实当时的官方通道（OSSRH staging 与 Central Portal 的插件不同），
> 那时再加一个 profile，**不要**把内部私服的地址替换成 Central 地址。

## 6. 发布说明

见 [`CHANGELOG.md`](../CHANGELOG.md)（0.1.0 的条目已按批次写好，发布时补发布日期与 tag 链接）。
