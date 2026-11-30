# Changelog

本项目的版本号真源是父 POM 的 `<version>`（`net.hegq:mos4j`）。

## 未发布 —— Gemini 主线切到 Interactions，GenerateContent 留作独立方言（2026-11-30）

> 动因：Google 当前主线是 **Interactions**（`POST {base}/interactions`，类型化 `steps[]`，
> 以 `interaction.completed` 事件收尾）；旧线格式（`candidates[]` + `finishReason`）仍在存量网关里跑。
> 把两套线格式塞进一个适配器只能靠 `if`，所以按 **wire family** 分成两个方言。

### 变更（破坏性：协议 id 换位）

- **`gemini` = Interactions**（`protocol/gemini/` 根包）：`GeminiInteractionsModel` / `GeminiInteractionsConfig` /
  `GeminiInteractionsDtos` / `GeminiInteractionsStreamRules`；`PROVIDER = "gemini"`。
- **`gemini-generatecontent` = 旧协议**（`protocol/gemini/generatecontent/`）：原四类迁过去并改名为
  `GeminiGenerateContentModel` / `…Config` / `…Dtos` / `…StreamRules`；`PROVIDER = "gemini-generatecontent"`，
  错误前缀同步。**行为一字未改**（`candidates[0]` / `finishReason` 终止判定 / `require_finish` 逃生阀 / EOF 后读 usage）。
- **`Protocol` 四个值**：`OPENAI` / `ANTHROPIC` / `GEMINI` / `GEMINI_GENERATE_CONTENT`；环境变量名由 `name()` 派生，
  所以旧方言读 `GEMINI_GENERATE_CONTENT_API_KEY` / `_BASE_URL` / `_MODEL`。
- **`ChatModels`**：`ofGemini` → Interactions；新增 `ofGeminiGenerateContent(config)` / `ofGeminiGenerateContent(config, requireFinish)`。
- **入口缺省基址**走 GA `https://generativelanguage.googleapis.com/v1`（beta 面由宿主显式传 `/v1beta`）。
- **门面**：`Mos4j.Protocol` 四值；`requireFinish` 只对 `GEMINI_GENERATE_CONTENT` 生效，用在别处（含主线 `gemini`）
  或宿主自带模型上 **fail-fast**，错误文案点名旧协议与「Interactions 以 `interaction.completed` 收尾」。
  `defaultModel` 的 Gemini 分支改走 `ofGeminiGenerateContent`（保持「旧方言才有结束原因」），CLI 用法文本补新 id。
- **请求形状（Interactions）**：模型名在 body（路径固定 `/interactions`）、头 `x-goog-api-key` + `api-revision: 2026-05-20`、
  系统提示走顶层 `system_instruction`、工具历史是 `function_call` / `function_result` 步骤、
  结构化输出是顶层 `response_format {type:"text", mime_type, schema}`；空 `generation_config` 不下发。
- **流完整性（Interactions）**：`interaction.completed` / `interaction.cancelled` / `error` 任一即完整；`isFinal()` 恒 false
  （读到 EOF，尾随 usage 不丢）；没有显式终止事件 = 截断。

### 测试

- 新增 `GeminiInteractionsStreamRulesTest`（6）与 `L1GeminiInteractionsScenariosTest`（17）+ 语料
  `model/gemini/i1-text-stream.sse` / `i2-function-call.sse` / `i3-truncated.sse`。
- 旧测试与语料 `git mv` 到 `gemini/generatecontent` 包与 `model/gemini-generatecontent/`（`g1`/`g2`/`g5a`/`g5b`），
  断言一字未改。
- `ModelSupportTest` / `Mos4jProtocolKnobsTest` / `Mos4jAssemblyTest` 跟着四个方言名与「逃生阀只对旧协议」改口径；
  `examples/model` 的报文抽样用例从「三协议」扩到「四协议」。

### 基线

- 四套 reactor 全绿（2026-11-30 实跑）：默认 **1191 / 0 / 0 / 7**、`-Pstarter` **1216**、`-Pexamples` **1270**、
  `-Pexamples,mcp` **1273**；`./mvnw` 在本工作区不可用（wrapper 属性被删），用系统 `mvn -o -B`。

## 未发布 —— 取消缺省模型名：模型名是装配的必填项（2026-11-30）

> 动因：`Protocol` 曾带一张「kind → 缺省模型名」的表。这是画蛇添足——各家账号上开通了
> 哪些模型，SDK 无从知道；写死一个名字等于赌它「还在、还开通、名字没改」，
> 赌输的表现是「跑了半年突然 404」，错在运行期、离改动很远。

### 变更

- **`Protocol` 不再携带模型名**：删掉 `defaultModel()` / `defaultModel(ModelKind)` 与内部那张表；
  `kinds()` 改为显式入参（矩阵仍从它派生，`ModelSupport` 一字未改）。
- **新增 `assembly.ModelNames.require(config, dialectId, kind)`**：八个装配入口共用一句话——
  缺模型名就在装配期 fail-closed，并点名该给什么：
  `llm: 装配 openai 的 CHAT 模型要给出模型名（ProviderConfig.model，或环境变量 OPENAI_MODEL）`。
- **适配器层同样不留缺省**：`OpenAiRealtimeModel` / `DashScopeImageModel` / `DashScopeVideoModel` /
  `AzureDocumentConnection` 的 `DEFAULT_MODEL` 常量全部删掉，构造时缺模型名直接报错。
- **保留的缺省**（不是「账号能力」）：`DEFAULT_BASE_URL` / `DEFAULT_API_VERSION` / `DEFAULT_TIMEOUT`。
- **门面**：`Mos4j.defaultModel(...)` 的取值顺序变为 参数 → 环境变量 → **报错**；只改 javadoc，
  行为由底层 fail-closed 生效。
- **examples**：`model` 的 `DEFAULT_*_MODEL` 常量删除（`ModelConfig.resolve` 只剩两档）；
  `agents` / `mcp` / `recovery` 三处 `defaultModel(..., null)` 改为传 `System.getenv()`
  （这些示例此前传空表，密钥与模型名永远取不到）。

### 测试

- `AssemblyTruthTest`：`missingModelNameFailsClosed` / `blankModelNameFailsClosed` /
  `givenModelNameReachesTheWire` / `standardRegistryFailsClosedWhenModelNameIsMissing` 换掉原来的
  「缺省模型名落到线上」三条；`ModelSupportTest.defaultModelNamesByKind` 换成
  `kindsComeFromTheEnumTable`。
- 每族一条 fail-closed：`SpeechAssemblyTest` / `ImageVideoAssemblyTest` /
  `Mos4jAssemblyTest`（门面）。
- 示例：`ModelConfigTest` 的取值顺序用例改成两档 + 「模型名留空交给装配期报错」。

### 基线

- 四套 reactor 全绿（2026-11-30 实跑）：默认 **1168 / 0 / 0 / 7**、`-Pstarter` **1193**、
  `-Pexamples` **1247**、`-Pexamples,mcp` **1250**；本批是纯删除 + 断言改写，
  用例数净减 1（`ModelSupportTest` 两条旧用例合成一条 kind 表断言；starter 新增一条
  「缺模型名 fail-fast」）。

## [0.1.0] — 未发布

首个发布版。内容按交付批次排列（每批都有守护测试，文末列机械门基线）。

### 框架本体

- **J1 最小垂直切片**：OpenAI 协议 + 工具 + 会话（JSONL）+ ReAct 驱动；字段名冻结清单（80 条 / 71 名）。
- **J2 安全纵深**：双轨制（Hook / Guard 分离）、载荷冻结、审批四档（含 `UNAVAILABLE`）、审计事件不进投影。
- **J3 文件与沙箱**：文件 jail（词法 + Realpath 双校验）、写前观察门（read-before-write）、命令沙箱、Describe 边界快照。
- **J4 上下文工程**：输出限流（行/字节双限 + 定向保留）、截断落盘逃生通道、压缩（两段式 token 估算）、提示词分节装配。
- **J5 工具面**：`grep` / `glob` / `ls` / `current_time` / `grant_access` / `tool_search` + `activate`（延后加载）/ `web_search` / `web_fetch`（SSRF 五条防线，全在可替换的缺省后端里）。
- **J6 协议与硬化**：Anthropic + Gemini 协议适配、取消贯通、**重试装饰器**、并发硬化、fuzz、SDK 门面 + CLI。

### 技能机制（J7）

- `SKILL.md` 目录发现 + 渐进式披露 + 条件注册的 `skill` 工具（工具面 13 → 14）。
- 两个审计事件（`skill/activate` / `skill/allowed-tools-mismatch`）+ `SkillAudit`。
- 原子重扫（数据面刷新，不是组件热加载）；Starter 相对目录以 `mos4j.workspace` 为锚。

### 路径强制（J8，macOS 优先）

- macOS Seatbelt：profile 形态与规则顺序与 Go 一致（`deny file-write*` + `/dev/null` + 逐写根放行）。
- SDK **缺省装配**（写根 = 工作区）+ **动态写根**（`grant_access` 授权后下一次 shell 调用生效）。
- 装配期可用性探测（不通就报错，不退化成「没隔离的假装隔离」）+ 显式出口 `noPathScope()`。
- Linux Landlock 后端代码在位（JDK 25 FFM，零依赖零 JNI）但**未在 Linux 验证 → 默认不装配**；Windows 未实现。

### 能力缺口收口（与参考实现逐项对位后）

- **policy 可见性接线**：可见性与运行时守卫读同一份名单（`PolicySlot`），不再出现「看得见却调不动」。
- **ChatModel 装饰器**：`Logging` / `Timeout` / `Fallback` / `Caching`（显式嵌套；`Caching` = **本地**结果缓存，与服务端 prompt cache 不是一回事）。
- **运行期模型目录**：`ModelOption` / `SwitchableChatModel` / `ModelCatalog`（切换下一轮生效，凭据不进快照）。
- **Describe 补充与关闭**：`DescribeContributor` 槽 + `Agent implements AutoCloseable`（幂等、逐个关、关不掉不拖垮其余）。

### MCP 客户端（2026-11-08 起并入 `mos4j-tool`）

- 官方 MCP Java SDK **2.2.0**（2026-11-18 由 2.1.0 升级；不手写 JSON-RPC）；官方 SDK 在 `mos4j-tool` 里是 **optional 依赖**（不传递给下游宿主），要用 MCP 的宿主自己显式声明官方 SDK 坐标；包路径仍是 `net.hegq.mos4j.mcp`。
- 真 stdio 子进程 E2E、多服务器管理器（两阶段换代 / 失败隔离 / scope 隔离）、三档曝光（direct / deferred / hidden）。
- 服务器说明每会话注入一次（32KB 预算、user 侧）；**认证**（每次请求取一次 token，401/403 归认证类）；**资源工具三个**。
- `mcp_servers` 提示词分节；Describe 快照；`Agent.close()` 一并关掉连接与子进程。
- MCP 工具与资源工具**不进**内置 14 工具冻结清单。

### 其他

- **Jackson 3**（`tools.jackson.core:*:3.2.4`）；YAML 用 SnakeYAML Engine。
- **Spring Boot 4.1.2**（2026-11-18 由 3.5.16 升级）：Spring Framework **7.0.10** / Jakarta EE 11 线。
  代码**零改动**（`@AutoConfiguration` / `@ConfigurationProperties` / `ApplicationContextRunner` / `AutoConfigurations` 全部兼容），
  `META-INF/spring/...AutoConfiguration.imports` 机制在 4.x 仍有效（实测加载 31 个配置属性元数据正常生成）。
  **连带影响：Jetty 工具链** —— 4.1.2 的 BOM 把 Jetty 管到 **12.1.14**，`mos4j-tool` 原先显式钉的 12.0.36 会与 BOM 管的传递构件混族；
  已两处（`jetty-ee10-servlet` / `jetty-server`）同步升到 12.1.14，MCP streamable-http 真服务器 E2E 3 条重跑通过。
  **Jackson 不被覆盖**：父 POM 的 Jackson 声明在 BOM import 之前（先声明者赢），`dependency:tree` 实测仍为 3.2.4 / annotations 2.22。
- **Spring Boot Starter**（按需模块，31 个配置属性，由 `spring-boot-configuration-processor` 生成元数据）：路径强制开关、`require-finish`、`max-tokens`、技能目录等。
- **对外版本 API**：`net.hegq.mos4j.core.Version`（与 Maven 坐标同步，由 `VersionTest` 对齐）+ CLI `--version`。
- **许可证**：MIT（仓库根 `LICENSE` + POM `<licenses>`）。
- **发布配置**：`release` profile（源码 / javadoc 附件 + GPG 签名）、`internal-publish` profile（内部私服地址，**由 `-D` 注入**）、`<scm>` 元数据；**发布目标：内部私服**（Maven Central 暂缓），私服地址与凭证待填。
- **CLI**：`--skills DIR`（可重复，技能目录）。
- **CI**：新增 `examples` job（`-Pexamples verify` + `-Pexamples,mcp verify` + examples 依赖审计）；C6 源码扫描范围覆盖 **6 个 SDK 模块的 `src/main` + `src/test`**；根工程的 `-Pmcp` job 已删（MCP 进默认 reactor）。
- **MCP**：streamable-http 真服务器 E2E（测试作用域嵌入式 Jetty）、结果投影按类型占位、deferred 工具同轮再声明（MCP 层已证明）。

### SDK 由十二模块合并为六模块（2026-11-08）

- **模块清单**：`mos4j-core` / `mos4j-model` / `mos4j-runtime` / `mos4j-tool` / `mos4j-session` / `mos4j-agent`。
  合并前是十二个过细的模块（`llm` / `fs` / `sandbox` / `tool` / `session` / `hook` / `execpath` / `context` / `driver` / `policy` / `sdk` / `mcp`）。
- **改名**：`mos4j-llm` → **`mos4j-model`**（包路径 `net.hegq.mos4j.llm.*` → `net.hegq.mos4j.model.*`；
  原 `llm.model` 子包上提，消除 `model.model`）；只承载**对话补全形状**的模型（ASR / TTS / 图像生成将来另立按需模块）。
- **MCP 并入 `mos4j-tool`**：包路径仍是 `net.hegq.mos4j.mcp`（不破坏既有 import）；
  官方 MCP SDK（`mcp-core` / `mcp-json-jackson3`）在 `mos4j-tool` 里是 **optional 依赖**，不传递给下游宿主；
  根工程的 `-Pmcp` profile **取消**（MCP 进默认 reactor），examples 侧只留局部 `mcp` profile（`-Pexamples,mcp`）。
- **边界门从模块级改为包前缀级**：合并后同层能力住进同一模块，依赖方向改由
  `BoundaryRulesTest` 守（能力层包不得 import `agent` / `driver` / `sdk` / `cli`），并新增「默认 reactor 恰为六个模块」的门。
- **`DescribeContributor` 下沉到 `net.hegq.mos4j.core`**：解决 tool → agent 与 agent → tool 的 Maven 环（零依赖共享 SPI）。
- **依赖纪律**：父 POM 禁列不变；官方 MCP SDK 需要的 `org.slf4j*` 例外由原 `mos4j-mcp` 改挂到 `mos4j-tool`
  （窄 enforcer 覆盖，**范围不变**：Spring / Guava / ORM / Lombok / Logback 仍禁）——登记为 SI-52。

### Go 差异 13 项全部补齐（2026-11-08）

> 逐条语义见 [`docs/contract/GO-DIFF.md`](docs/contract/GO-DIFF.md)，公开 API 见 [`docs/contract/API.md`](docs/contract/API.md) §3.15。

- **子代理（#1）**：普通工具模型——独立会话、收窄工具面（声明白名单 ∩ 父可见集）、固定 JSON 回执、清单进静态系统提示词；子代理失败仍是**普通工具结果**，不让父轮次失败。
- **续跑（#2）**：`ResumeOptions` + 专用 `NothingToResumeException`；沿用原轮次号、载荷原样重放、走普通安全链、无可续时保持挂起。
- **审批先验（#3）**：同轮 + 同调用 + 同工具且仍悬空才复用；只有 `APPROVED` / `REJECTED` 可复用；复用仍写完整审计对。
- **会话派生读（#4）**：五个纯读方法（待答审批 / 审批结果 / 同轮决定 / 中断轮次 / 悬空调用）。
- **协议注册表（#6）**：`ModelRegistry`（名字 → 工厂，`Map<String,String>` 配置，未知名字 fail-closed）。
- **提示词构建器（#8）**：宿主可显式注入分节构建器（与整串互斥）；框架在宿主 Builder 的**副本**上装配自己的分节。
- **取消原因（#11）**：`CancellationToken.cancel(cause)` / `cause()`（首次原因生效），原因进 `turn/end.error`。
- **运行期可调参数（#12）**：`Agent.setConcurrency` / `setMaxDecisionRounds` / `setRules`（每轮现取；参数级规则需装配期先装）。
- **本地缓存装饰器（#13）**：`CachingChatModel`（只缓存非流式成功；缓存键覆盖完整请求上下文）。
- **示例集（#10）**：8 个示例模块 + 共享 testkit（脚本化模型替身，**不碰网络**）；独立 `examples` profile，不进默认 reactor。（2026-11-18 新增 `model` 纯模型示例：直连 `ChatModel`，非流式 / 流式 / 多轮 / 三协议装配 / 期限取消；守护 `ModelExampleTest` 6 条，协议层用本地假 HTTP 端点抽样，不碰外网。2026-11-19 模型族扩展后补上装配面：`ModelSurface`（registry / catalog / 装饰器链 / 异步任务与产物）+ `ScriptedTaskPoller`，守护 `ModelSurfaceTest` 13 条；同日再把它做成**循环对话**（`ModelChatLoop` + `--loop`，宿主自留历史）并把配置收进 **`ModelConfig` 常量**，守护 `ModelChatLoopTest` 11 条 + `ModelConfigTest` 7 条，该模块 19 → **37 条**；`STREAM_IN_LOOP` 开关后 `ModelChatLoopTest` **13 条** + `ModelConfigTest` **8 条**，该模块 → **40 条**。）
- 有意差异登记为 **SI-43…SI-51**（装配形状与失败时机不同，语义等价）。

### Go 差异补齐与复核（2026-11-07）

- **补齐三项**（源码级初查选定的 #5 / #7 / #9）：
  - **压缩三开关**：`CompactionFailurePolicy`（fail-closed / skip-and-continue）、摘要超时（缺省 3 分钟，`Duration.ZERO` = 不限，负值拒绝）、`disableCompaction` 与已装压缩器冲突时 fail-fast；压缩失败**不写**半截事件（冻结清单无 `failed` 字段），只经回调报告。
  - **上下文文件装配**：候选名单与扫描顺序与 Go 同口径（全局目录 → 由向外内 → 工作目录）、真实路径去重、BOM 去除、32KB 预算、行边界裁剪、缺目录 fail-closed、坏文件降级为 warning；内容进静态系统提示词，warnings 进 Describe caveats；Starter 新增 `mos4j.context-files.*`。
  - **运行期根目录管理**：`Agent.addRoot/addReadRoot/addWriteRoot/removeRoot/roots`（读写分离、锚点不可移除、移除未知根报错），文件工具与 shell 沙箱共用同一份根集合。
- **逐行复核后补记的差异**：未实现项由 7 项增至 **10 项**（新增：取消原因、运行期可调并发/轮数/参数规则、`llm.WithCache`）；**这 10 项已于 2026-11-08 全部补齐**（见上一节）。
- 有意差异登记为 SI-39…SI-42（装配形状与失败时机不同，语义等价）。

### 已知边界（发布时照实写进说明）

- macOS Seatbelt 的**强制效果**未在真机验收（本机 `sandbox_apply: Operation not permitted`）——验收包见 `tools/seatbelt-acceptance/`。
- Linux / Windows 后端未验证 / 未实现。
- 技能 `allowed-tools` 只诊断不生效（不造第二套安全真相）。
- 评审表 `docs/contract/REVIEW-SHEET.md` 的逐行人工签字是发布前的最后一道门（115 条判定项，**111 条待签**）。
- 相对 Go 参考实现的 **21 项能力缺口已补齐**（2026-11-15 第六轮补 #24/#25/#26：与 Go v0.2.0 之后三个提交对齐）；但**机器测试 ≠ 跨语言回放**——回放比对尚未做，登记为 B25（需人做）。
- **空回复不再冒充完成**（2026-11-15，对齐 Go `ff229ec`）：模型这一轮既无正文（空白算无）又无工具调用时，本轮以 `turn/end{reason:"error"}` 收尾并抛 `NoAnswerException`（宿主可精确 `catch`），**不记 `completed`**。事实照旧留痕（assistant 事件的思维链与用量都在），但空回复**不进模型投影**（部分厂商拒收「既无 content 也无 tool_calls」的 assistant 消息，一个空回复能把会话卡死）。⚠️ 行为变更：以前这种轮次返回空串并记 `completed`。
- **`finishReason` 落日志**（2026-11-15，对齐 Go `c610f9f`）：assistant 事件新增 `finishReason`（`omitempty`，未设置时键不出现），截断的正文照样交付但日志能分出「说完的」与「被切开的」。⚠️ **冻结字段清单由此变更**：80 条 / 71 个唯一名 → **81 条 / 72 个唯一名**（名字集合 SHA-256 `3d35911d…` → `ee43c9dd…`，文件字节 SHA-256 `aeb48e08…` → `a5938d52…`）。
- **流式增量出口已打通**（2026-11-14）：`Mos4j.Builder.onChunk(Consumer<StreamChunk>)` / `Config.Builder.onChunk(...)` 现在能把增量交给宿主。此前 `RunContext.onChunk` 与驱动侧全通，但门面没有入口——宿主能开 `stream(true)` 却拿不到任何增量。⚠️ 仍在调用线程同步回调，慢消费者会拖慢决策。
- **Gemini 结构化输出已实现**（2026-11-14）：`json_schema` → `responseMimeType=application/json` + `responseSchema`；`json_object` → 只发 MIME（对齐 Go。`name` 在 Gemini 协议无落点，不下发）。同时修正 `GenerationConfig` 把未设置字段发成 `null` 的问题（Go 全字段 `omitempty`）。仍未与真实 Gemini 服务对括。
- **`web_fetch` 的真实公网验收已完成**（2026-11-09）：本机实测 `https://example.com/` 200 `text/html; charset=utf-8`（title=Example Domain）、`http://example.com/` 200、`httpbin.org/status/404` → 404 当结果、`httpbin.org/gzip` gzip 正常解、跨源重定向拒绝、`http://127.0.0.1:1/` 拒绝内网（均为预期）。Wikipedia 超时系**本机 DNS 污染**（`curl` 同样超时、`dig` 得 `31.13.88.169` / `2001::1`），不是代码缺陷。仍未验的：反爬拦截、重定向到 CDN、需客户端证书的站点。
- **本轮由真实公网验收发现的真安全缺陷已修**：`PublicAddresses.isPublic` 当时放行 NAT64（`64:ff9b::7f00:1`）/ 6to4（`2002:7f00:1::`）/ Teredo（`2001::1:2:3:4`）与 TEST-NET、`0/8`、`224/4` 起整段——是**真实可用的 SSRF 绕过**（实例：本机 DNS 给 `en.wikipedia.org` 返回 `2001::1`，整条解析结果被当公网）。现按 Go `TestIsPublicIP` 完整清单（23 private + 4 public）逐条断言；内嵌 IPv4 一律拒（GO-DIFF #22）。

### 机械门基线

- 默认 reactor **980 通过 / 0 失败 / 0 错误 / 7 跳过**（六模块，116 个测试类）；`-Pstarter` **1004 / 7**；`-Pexamples` **1041 / 7**（示例自身 61 条）；`-Pexamples,mcp` **1044 / 7**（示例自身 64 条）。（2026-11-19 模型族扩展后复跑；3.2 节的 930/954/962/965 为 2026-11-18 的旧值。）
- 6 个 SDK 模块 + starter + examples 8 模块 `dependency:analyze` 无告警（model 于 2026-11-18 实核；2026-11-19 复跑受本机沙箱限制未能执行——`~/.m2` 不可写）；C6（Spring / `java.util.regex`）均 0；裸 NUL 字节 0。

---

## 未发布 —— 二次复核修复（2026-11-08）

> 触发问题：「除了验证，其他都 OK 了么」——逐项核对时用**出站报文抓包**发现的真缺口。
> 两者都不是文档问题，而是「声明了但没做到」：一个会让真实服务商多轮调用直接 400，一个让宿主以为发了的多模态内容静默消失。

### `mos4j-model`：**请求侧 `reasoning_content` 回传**（对齐 Go `injectReasoningContent`）

- DeepSeek / Qwen 等 thinking 模式要求把上一轮的思维链原样回传，不回传不是「少一个可选字段」而是**第二轮直接 400**。
- 修复：公开 `Message.reasoningContent` 本来就存着值，但出站报文里从来没有它（`MessageParam` 没这个字段）。现在 `MessageParam` 新增 `reasoning_content`，只对 **role=assistant 且非空**赋值；Go 因为生成的请求结构体没这个字段只能序列化后做字节注入，Java 的请求 DTO 是自己写的，多一个字段即得同样报文。
- **只改 OpenAI 兼容协议**：Anthropic 侧 Go 也不回传 thinking 块，不算缺口。
- 守护：`OpenAiChatModelTest.reasoningContent_isEchoedOnAssistantMessages` / `reasoningContent_absentWhenEmptyOrNonAssistant`。

### `mos4j-model`：**`ContentPart` 的 `audio` / `file` 三协议真实现**（对齐 Go `toOpenAIContent` / `anthropicContent` / `geminiParts`）

- 修复前：`file` 块出站是 `{"type":"file"}`（url / data 全丢）；Gemini 的 `audio` / `file` 直接丢掉——宿主以为发了，其实没发。
- **OpenAI**：`image` / `file` 都走 `image_url`（URL 优先，否则 `data:\u003cmime\u003e;base64,\u003cdata\u003e`，mime 缺省 `image/png`）；`audio` 走 `input_audio`，格式映射改成 Go 的口径（`audio/mpeg`→`mp3` 等，未知→`mp3`）。
- **Anthropic**：`file` → `document` 块（base64，`media_type` 原样用宿主给的 MIME，**不**补 `image/png`）；`audio` **不发块**（Go 也忽略，Anthropic 无对应块类型）。
- **Gemini**：`Part` 新增 `fileData`（含 `FileData` record）；`image` / `audio` 有 URL 走 `fileData` 否则 `inlineData`；`file` 只走 `fileData`。
- 守护：OpenAI 4 条 + Anthropic 2 条 + Gemini 4 条（全部断言出站报文）。

### 新的有意差异与登记

- **SI-53（新增）**：未知内容块类型 **fail-fast**（`IllegalArgumentException`），而不是 Go 的「当 `text` 兜底」。理由：把未知块当文本发 = 把空字符串送上去，模型看到的请求与宿主想的不一样且两端无错误线索。

---

## 未发布 —— web 工具与能力位对齐（2026-11-09）

> 触发问题：「还有什么功能需要处理的」——逐项核对 B 表 / 源码 TODO / GO-DIFF 对位表时，发现 **web 工具从未进入差异清单**。旧文档的「✅ 完全一致」只对工具名成立。

### `mos4j-tool`：`web_search` 参数与回执形状对齐 Go（GO-DIFF #17）

- **参数**：新增 `queries[]`（首选，1–4 条并行搜索后按 URL 去重合并）；`query` 降为单条容错；`limit` 缺省与上限都是 **8**（原为 5 / 10，与 Go 的 `DefaultMaxResults` 不符）。
- **回执**：纯文本 → **结构化 map**（`queries` / `summary` / `note` / `sources` / `count` / `truncated` / `content`），`ExecPath` 序列化成 JSON 回填（与 Go `json.Marshal` 同效果）。
- **失败语义翻案**：原实现把 provider 非 2xx 当结果回执；复核 Go 的 `Search.Execute` 后确认是**工具错误**（`web_search 失败: %w`）。只有「部分查询失败」才用结果 + `note`；全部失败才算整体错误。
- **接口破坏性变更**：`SearchProvider.search(String, int)` → `search(List<String>, int) → Outcome`；只有单查询 API 的服务商实现 `SearchProvider.Single` 后用 `WebSearchTool.of(...)` 装配（虚拟线程并行 + 去重 + 部分失败容忍）。
- 守护：`WebToolsTest` 9 条（结构化回执逐字段 / 多查询去重 / 单条容错 / 参数校验 / `limit` 钳制 / 失败是工具错误 / 部分失败进 note / 全部失败是错误）。

### `mos4j-tool`：`web_fetch` 抽出可注入 `Fetcher`（GO-DIFF #18）

> **已被下一节取代**：本节的 `Fetcher` 形状（`fetch(FetchRequest)` / `name()="pinned"` / 四条防线分居工具层与后端）在随后一轮全对齐中**二次重构**，保留此段仅作变更历史。

- 新增 `Fetcher` 接口（`name()` + `fetch(FetchRequest)` + 默认 `lastReadTruncated()`）；`PinnedConnector` 从「唯一实现」降为**缺省实现**（`implements Fetcher`，`name() = "pinned"`）。
- `WebFetchTool` 构造器：`(PinnedConnector, int)` → `()` / `(Fetcher)` / `(Fetcher, int)`。
- **换掉实现 = 换掉防线**：缺省 `PinnedConnector` 带四条 SSRF 防线（公网校验 / 地址钉住 / 同源重定向 / 体积超时），需要走代理 / 专线 / 测试内网的宿主自备实现并一并接过访问策略责任。
- 守护：`WebToolsTest` 3 条（自备后端可注入并拿到 `maxBytes` / 截断标记渲染成附注 / 必填校验）。

### `mos4j-model`：Anthropic 能力位对齐 Go（GO-DIFF #19）

- 删掉 `capabilities()` 里的 `STRUCTURED_OUTPUT`：Anthropic 协议根本没有 `response_format`，声明了就是假的（宿主会据此发 `responseFormat` 然后被无声忽略）。
- **保留 `REASONING`**：Java 侧真的实现了（`reasoningEffort` → `thinking.budget_tokens` + `thinking` / `thinking_delta` 两通道）——这里 Go 不声明属**欠报**，不是我们多报。
- 守护：`L1AnthropicScenariosTest.a_capabilitiesHaveNoStructuredOutput`。
- [`docs/contract/GO-DIFF.md`](docs/contract/GO-DIFF.md) 新增 #15 / #16 两条（均为「声明了但没做到」的真缺口，已修复）；`SELF-INVENTED.md` 新增 SI-53；评审表 113 条判定项 / **109 条待签**。

---

## 未发布 —— web_fetch 全对齐与传输层可测化（2026-11-09）

> 触发问题：「web_fetch 要不要全对齐 Go」——逐项核对 Go `tool/web/fetch.go` 与 `web.go` 后发现，**不只是缺 4 个特性，而是分层错了**：
> Java 把 SSRF 防线放在工具层，Go 全放在缺省后端；结果「换后端 = 换防线」在 Java 侧不成立（实测：注入后端被工具层拦死）。

### 分层重做：防线全部下沉到缺省后端（GO-DIFF #18）

- **工具层**（`WebFetchTool`）只做参数校验、字符截断、回执整形——**不解析 DNS、不跟重定向、不做地址判定**；`Fetcher` 可为 `null`，未装配在**执行期** fail-closed（对齐 Go `Fetch.Execute` 的 nil 检查，错误文案 `url 不能为空` / `web_fetch 未装配抓取后端（宿主注入 Fetcher 后才可用）` 都不带 `web_fetch 失败: ` 前缀）。
- **后端**（`PinnedConnector`）带全部五条防线 + 内容归类 + HTML 清洗；`Fetcher` 是可替换接口。
- **地址钉住改用裸 Socket**：`HttpURLConnection` / `HttpClient` 无拨号钩子，`Proxy.Type.DIRECT` 会忽略代理地址并重新解析主机名 = **假钉住**。现在手写 HTTP/1.1 GET（状态行 / 头 / chunked / gzip / 字节上限 / TLS-SNI）。
- **回执 6 键固定都在**（`url` / `status_code` / `title` / `content_type` / `truncated` / `content`）：Go 的 map 字面量无 `omitempty`；空标题发 `""`、`truncated` 发 `false`。上一版的「空值省略」**作废**。
- **非 2xx 是结果不是错误**（404 带 `status_code` 正常返回，因为「资源状态」本身就是模型要的信息）；**缺 Content-Type 响亮失败**（旧「空类型按文本」的宽容行为推翻）。

### 新公开面

- `FetchLimits` record（5MB 字节 / 10 万字符 / 30s / 5 跳 / UA，`defaults()` + `normalized()`）；`FetchResult` 顶层 record。
- `Fetcher`：`name()` + `fetch(String, FetchLimits)`（**破坏性变更**：旧 `fetch(FetchRequest)` 与 `lastReadTruncated()` 删除）。
- `Resolver` / `Dialer` 两个函数接口（对齐 Go 的 `HTTPFetcher.Resolver` / `.Dial`）：只注入解析器仍钉住（地址来源变了、防线不变）；注入拨号器就不再钉住（责任转移，javadoc 明写）。
- `PinnedConnector.name()` 返回 `"http"`（对齐 Go `HTTPFetcher.Name()`）。

### HTML → 纯文本

- 新增 `HtmlText`（包内可见）：标题提取、四类块级/脚本块处理、十项命名实体 + 十进制/十六进制数值实体、两趟解码、逐行压空白；六条正则逐字移植 Go，用 RE2J（C6 禁 `java.util.regex`）。
- **期望值用真 Go 产出**：本机 `go1.27.0` 跑参考实现（`.j7log2/htmlref/`），发现 3 处自写期望错，`HtmlText` 实现本身零修改。
- **两处有意偏离 Go**（登记 GO-DIFF #20 / #21）：Go 的十六进制实体解码因去前缀漏字符**从不生效**（`&#x41;` 原样输出），Java 按意图解；Go 对代理对码点输出 U+FFFD，Java 保留实体原文。
- **一处对齐 Go 可观测行为而非注释意图**（GO-DIFF #22）：Go 的四个内嵌 IPv4 分支实际永远返回 false（`embeddedIPv4` 返 16 字节 → `v4[0]==0` 必中），所以 NAT64 / 6to4 / Teredo **一律拒**；Java 同结论，不按内嵌地址放行。

### 测试

- `PinnedConnectorTransportTest`（**22 条，真 socket**）：出站报文与 Host / chunked + trailer + 非法长度 / gzip / 头名大小写 / 字节与码点双上限 / 404 / 三类非文本与缺 Content-Type / 同源与跨源重定向 / 跳数上限 / 注入解析器仍拦私网 / 非 HTTP 响应。
- `PinnedConnectorTest` **9** / `HtmlTextTest` 9 / `WebToolsTest` 22（search 9 + fetch 13）。
- `mos4j-tool` **315 → 358 → 359**；四套基线 **869/893/894/897 → 912/936/937/940 → 913/937/938/941 → 922/946/948/951 → 930/954/956/959 → 930/954/962/965 → 980/1004/1025/1028 → 980/1004/1041/1044**（末段 2026-11-19：模型族扩展（retry / decorate / catalog / wire / kind 谱系）+ model 示例跟上装配面 + 示例变循环对话与配置常量 + 循环对话可走流式 + 收掉 chat 示例里的异步/产物演示）。

---

## 未发布 —— wire 层：协议无关的 SSE 分帧 + 流终止判据（2026-11-18）

> 动因：eucp-ai（网关平台）需要把上游厂商协议**原样透传**给下游客户端——`event:` / `id:` / 多行 data 不能丢，「只挑 data 行」的行级读取不够用。抽出的共用面是 **wire 层**（SSE 事件级分帧 + 流终止判据）；统一模型投影层不共用（eucp-ai 用不上投影）。

### `mos4j-model`：`net.hegq.mos4j.model.wire`

- **`SseEvent`**（record：`event` / `id` / `data`）+ **`SseEventReader`**（事件级分帧，WHATWG `text/event-stream`：空行派发、`: 注释`跳过、多行 data 用 `\n` 连接、`event:`/`id:` 字段归位（id 跨事件保留）、字段值去一个前导空格、BOM 剔除）。**有意偏差**：EOF 时宽松派发未完成事件（对齐旧行级实现的即时处理；「流算不算完整」由终止规则判定，不进分帧层）。
- **`StreamTermination<T>`**（机制 M5 显式化）：`observeRaw(String)`（原始层哨兵，如 `[DONE]`/空 data 行）+ `observe(T)`（事件层证据）+ `isFinal()`（事件层终止事件已到）+ `streamIncomplete()`（流读完判定）。口径不变：**结束标记或结束原因任一到即完整，两者皆无才是截断；结束原因为空 ≠ 截断**。
- 三协议的终止判据从各自 `*ChatModel` 私有循环抽到 `protocol/*` 包的 **Rules 类**（`OpenAiStreamRules` / `AnthropicStreamRules` / `GeminiStreamRules`），三个 ChatModel 全部改走 `SseEventReader` + Rules——防「两份各自演化的 SSE 处理」漂移。**M5 行为零变化，L1 语料回归全绿**。
- **不引厂商 SDK**（openai-java / anthropic-java / google-genai）：chat 线协议稳定且实现成本已付；引 SDK 会破 I7 依赖纪律（SDK 基线仅 Jackson/RE2J/JDK）并引入 Jackson 2 vs 3 冲突。Spring AI 定位：可选适配器之一，不进内核。
- **语料规范化**：11 份 SSE 语料补事件间空行（anthropic 8 / openai 1 / gemini 2）——旧语料靠逐行处理的宽容度存活（连续 `data:` 行在事件级分帧下会合并成一个事件，JSON 解析会炸），现在是真实线格式。
- 守护：`SseEventReaderTest` 11 条（多行 data 合并 / 注释 / `id:` 跨事件保留 / BOM / CRLF / 单空格剥离 / EOF 宽松派发 / 停读 / 截断流与随机垃圾不抛异常）+ 三协议 Rules 终止单测 13 条 + L1 全量回归。
- eucp-ai 消费面（最终口径）：`transport.*` + `wire.*` + `protocol/*` 的 Config/Rules（将来按需加带 catch-all 的无损 DTO）；**不含** `ChatModel` 及统一模型投影。
- 基线：默认 reactor **930 → 954**（113 个测试类，0 失败 / 7 跳过）；全仓 `./mvnw verify` 绿。

---

## 未发布 —— `mos4j-model` 包布局整理：retry / catalog 子包（2026-11-18）

> 动因：`mos4j-model` 根包混了三类东西——纯抽象与值类型、重试家族、模型目录三件套。`wire` / `protocol` / `decorate` / `transport` 都已经是具名子包，根级 28 个类读不出边界。

### 破坏性变更（一次性，只付一次）

- **retry 家族 → `net.hegq.mos4j.model.retry`**：`RetryingChatModel`（含 `Sleeper`）/ `RetryPolicy` / `RetryPolicies` / `RetryExecutors`（后两个仍是包私有，随家族一起搬）。
- **catalog 三件套 → `net.hegq.mos4j.model.catalog`**：`ModelOption` / `ModelRegistry`（含 `Factory`）/ `SwitchableChatModel`。
- 根包回落到 **21 个类**：`ChatModel` 与抽象/值类型 + 契约异常（`ModelTimeoutException` 等**留在根级**——宿主 catch 的是契约，不是某个子包）。同步改消费方 import（`mos4j-agent` 的 `Agent` / `Config` / `ModelCatalog` / `sdk.Mos4j` 与测试）与测试所在包（`RetryingChatModelTest` → `model.retry`、`ModelRegistryTest` → `model.catalog`）。
- 依赖方向未变：`wire ← protocol/* ← 根级 ← retry/catalog`（两边都只依赖 `ChatModel` 与值类型），模块边界门与构建全绿。

### 测试

- 纯搬家、不改用例：「mos4j-model」17 类 / 140 用例（**该数字含包重组前的陈旧 surefire 报告，真实值 123**，见 2026-11-19 节）；全仓 **995 用例 / 118 类，0 失败 / 7 跳过**；`./mvnw verify` 绿。

---

## 未发布 —— 模型族扩展第 1 批：公共底座（`Artifact` / `TaskHandle`）+ kind 谱系与方言约定（2026-11-19）

> 动因：要接的模型不止 chat（百炼全谱：视觉理解 / omni / embedding / rerank / 文件解析 / TTS / ASR / 图像视频生成 / Realtime），
> 而当前统一模型层是 **chat 单族**、没有产物抽象、没有异步任务抽象。**建设初始不怕破坏**——趁公共契约未固化，先把底座与分层口径定死，chat 族随后下沉。

### 公共底座（`net.hegq.mos4j.model` 根级，跨 kind 共享）

- **`Artifact`**（sealed 接口）：二进制产物的统一表示。两种形态**用类型区分**：`InMemory`（字节在内存，构造时防御性复制；相等性按**内容**判——record 默认按数组引用判，会把同一产物说成两个东西）/ `OnDisk`（已落盘，只带位置 + 大小 + 媒体类型）。不变式 fail-closed：缺媒体类型 / 负大小 / 空位置 / 空字节一律构造即拒。
- **二进制不进 `Message.content`**（已定口径）：上下文会爆 / 审计记不下 / 可能带凭据跟着 prompt 走。模型侧只回引用，怎么用由宿主定；产物不自己写文件（写盘是宿主的权限边界）。
- **`TaskHandle` / `TaskStatus` / `TaskPoller`**：异步任务生命周期（图像 / 视频生成、文档解析这类「提交 → 轮询 → 取产物」）。`UNKNOWN` 状态 = 取值不认识，**不猜**（猜成功会拿空产物当结果，猜失败会误杀在跑的任务），且不算终态；**失败必带原因**（没原因的失败只能透传「任务失败了」）；底座只定义「刷新一次」，**不提供退避循环**——轮询节奏与超时是宿主策略（同取消语义：框架不替宿主做决定）。
- 归位口径：**跨 kind 的留根级**（`Usage` 家族 / `StatusError` / `ModelTimeoutException` / 新增四件套），**chat 专属的随 chat 族下沉**（T26）。

### 分层口径（先定死，避免按平台重复建设）

- **kind 谱系**：chat / 视觉理解 / 对话式 omni / embedding / rerank / 文件解析 / TTS / ASR / 图像生成 / 视频生成 / Realtime；生命周期五型：一次 JSON / 一次二进制 / SSE 单向 / WebSocket 双向 / 异步提交→轮询→取产物。视觉理解与对话式 omni **复用 chat**（`ContentPart.image*` + `MULTIMODAL` + `Request.modalities` + `Message.contentParts`），不另立 kind。
- **方言优先**：协议层目录为 `protocol.<方言>.<kind>`——**第一维度是方言（wire family），不是平台**。兼容性是方言级的：OpenAI 方言一份覆盖 DeepSeek / Kimi / Qwen 兼容模式 / 豆包 / 智谱 / SiliconFlow / OpenRouter / vLLM / Ollama / 百炼兼容模式；按平台分 = 同一套线格式写 10+ 份适配器。决策树：有现成方言就用它（平台差异走 Config）→ 「方言 + 私有扩展」仍用该方言 + 扩展钩子 → 真独有才开平台原生方言包。
- **平台差异三收口**：`Config`（baseUrl / apiKey / 鉴权方式 / extra headers / extra body）+ **方言扩展点（SPI）**（请求体扩展 + 响应投影钩子，**不允许方言包长出 `if (provider.equals(...))`**）+ 能力位由方言给缺省、Config 覆盖。已知不等价（usage 字段名 / `finish_reason` 取值 / 思维链字段名 / 并行工具调用 / 多模态字段名）逐平台登记偏差（范式照 `docs/contract/GO-DIFF.md`）。
- **批次计划**：T25 底座（本批）→ T26 chat 族下沉 `model.chat` → T27 协议层方言化 → T28 横切策略化 + `catalog` 按 kind 键化 → T29+ 逐 kind 落地（embedding / rerank → 文件 / TTS / ASR → 图像视频 → Realtime）。

### 测试与基线

- 新增 `ArtifactTest` 9 条 + `TaskHandleTest` 9 条（两种形态不混 / 字节防御性复制 / 内容相等 / 元信息不变式 / 失败必带原因 / 成功不带原因 / `UNKNOWN` 不算终态 / 产物列表不可变）。
- 「mos4j-model」17 类 / 123 用例 → **19 类 / 141 用例，0 失败 / 0 错误 / 0 跳过**；全仓 `./mvnw verify` 绿。
- **基线数字订正**：上一节（包布局整理）记的「17 类 / 140 用例」含包重组前的**陈旧 surefire 报告**（旧包名的 `ModelRegistryTest` 8 条 + `RetryingChatModelTest` 9 条各被算了两遍）——真实值 **123**（与 T23.6 的口径一致）。
- 环境备注：本机沙箱下 JUnit `@TempDir` 不可用（系统临时目录禁止创建），临时文件测试落在工程内 `target/`。

---

## 未发布 —— `mos4j-model` chat 族下沉 `net.hegq.mos4j.model.chat`（2026-11-19）

> 动因：**建设初始不怕破坏**——公共契约尚未固化时把 chat 家族一次整理到稳定层级，
> 免得 chat 长期留在根级成为「特例根」，后续每个 kind 族都要跟这个例外搏斗。**行为零变化。**

### 破坏性变更（一次性，只付一次）

- **14 个类型下沉到 `net.hegq.mos4j.model.chat`**：`ChatModel` / `Request` / `Response` / `Message` / `Role` / `ContentPart` / `Tool` / `ToolCall` / `Capability` / `StreamChunk` / `StreamEmitter` + chat 专属契约异常 `EmptyResponseException` / `StreamTruncatedException` / `StreamAbortedException`。
- **留在根级的是跨 kind 底座**：`Artifact` / `TaskHandle` / `TaskStatus` / `TaskPoller`（产物与异步任务）、`Usage` / `UsageDetails` / `InputTokenDetails` / `OutputTokenDetails` / `UsageJson`（token 计量，chat 与 embedding 共用，口径 M6 不变）、`StatusError` / `ModelTimeoutException`（宿主 catch 的契约异常）。
- **同步改所有消费方的 import**：`mos4j-model` 内 `protocol/*` / `decorate` / `retry` / `catalog`；`mos4j-session`（`Event` / `Projection` / `Transcript` / `Session` / `context/*`）、`mos4j-tool`（`ToolRegistry`）、`mos4j-agent`（`Agent` / `Config` / `ModelCatalog` / `sdk.Mos4j`）、`mos4j-spring-boot-starter`（`Mos4jAutoConfiguration`）。消费方里的全限定名写法（`net.hegq.mos4j.model.Request` 等）一并改写，**0 处遗留**。
- **测试随族走**：三个 L1 语料场景测试（`L1OpenAiScenariosTest` / `L1AnthropicScenariosTest` / `L1GeminiScenariosTest`）下沉到 `net.hegq.mos4j.model.chat`（它们是 chat 场景回归）；根包测试只留底座（`ArtifactTest` / `TaskHandleTest` / `UsageJsonTest` / `L1CorpusIntegrityTest` / `SseParserFuzzTest`）。
- **依赖方向**：`chat → 根级`（chat 依赖 `Usage` 等底座）；`protocol/*` → `chat` + 根级；`decorate` / `retry` / `catalog` → `chat`；**根级不依赖 chat**。

### 测试与基线

- **纯搬家、不改用例**：「mos4j-model」19 类 / **141 用例**；全仓 **972 用例**（core 20 / model 141 / runtime 99（7 跳过）/ tool 359 / session 147 / agent 206），**0 失败 / 0 错误**；`./mvnw verify` 绿（含 `BoundaryRulesTest`——包前缀级依赖方向未越界）。

---

## 未发布 —— 协议层方言化：`protocol.<方言>.<kind>`（2026-11-19）

> 动因：协议层的第一维度从「平台」换成「**方言（wire family）**」。兼容性是方言级的——OpenAI 方言一份覆盖
> DeepSeek / Kimi / Qwen 兼容模式 / 豆包 / 智谱 / SiliconFlow / OpenRouter / vLLM / Ollama / 百炼兼容模式；
> 按平台分 = 同一套线格式写 10+ 份适配器。包结构现在把「方言 × kind」矩阵立住：**后续加 kind 只加一格，不动已有格子**。

### 破坏性变更（一次性，只付一次）

- **包路径**：`protocol/openai` → `protocol/openai/chat/`、`protocol/anthropic` → `protocol/anthropic/chat/`、`protocol/gemini` → `protocol/gemini/chat/`（各 5 / 5 / 4 个类；测试包同步下沉：`OpenAiChatModelTest` / `OpenAiStreamRulesTest` / `AnthropicStreamRulesTest` / `GeminiStreamRulesTest`）。
- **全仓 import 改写**（含 `mos4j-agent` / `mos4j-session` / `mos4j-tool` / `mos4j-spring-boot-starter` 与 examples），**0 处遗留**；**行为零变化**。
- **eucp-ai 消费面路径变了**：`protocol.openai.X` → `protocol.openai.chat.X`（Config / Rules 同理）；**wire 层路径不变**（`wire.SseEventReader` / `wire.StreamTermination`）。

### 保留项（刻意的）

- **方言级共享层**（连接配置 / 鉴权 / extra body / 扩展钩子）**等第二个 kind 落地时再抽**——届时有两个实例才能定形共享面，现在抽就是猜。

### 测试与基线

- 纯搬家、不改用例：「mos4j-model」19 类 / **141 用例**；全仓 **972 用例**，**0 失败 / 0 错误**；`./mvnw verify` 绿。

---

## 未发布 —— kind 谱系的类型化身 + 目录按 kind 键化（2026-11-19）

> 动因：kind 谱系之前只是文字。目录与注册表都硬绑 `ChatModel`，宿主无法回答「这一项是什么 kind」。

### 新增

- **`net.hegq.mos4j.model.ModelKind`**（根包）：`CHAT` / `EMBEDDING` / `RERANK` / `IMAGE` / `VIDEO` / `SPEECH` / `ASR` / `FILE` / `REALTIME`——kind = 做什么，与方言（怎么说）正交；TTS / ASR / REALTIME 不塞进 chat 的 `Capability`。

### 破坏性变更

- **`catalog.ModelOption` 泛型化**：`record ModelOption<T>(ModelKind kind, String id, String label, T model)`；工厂 `ModelOption.chat(id, model)` / `ModelOption.chat(id, label, model)`；旧构造器 `ModelOption(id, label, chat)` 与访问器 `chat()` **已删除**（改用 `model()`）。消费方（`Agent` / `Config` / `sdk.Mos4j` / 测试）全部改 import 与类型。
- **agent `ModelCatalog` 按 kind 校验**：`List<ModelOption<ChatModel>>`；`kind != CHAT` 在装配期报错（`mos4j: 模型目录里的 X 不是 chat 模型（kind=Y）`）。

### 刻意不改（口径写进 API §3.21.4）

- 装饰器壳（`ChatModelDecorator` / `RetryingChatModel` / 缓存 / 日志 / 超时 / 降级）仍锁 `ChatModel`：各 kind 调用签名不同、无共同超类型可装饰，硬抽只能靠反射或 `Object`。
- `catalog.ModelRegistry` 仍产出 `ChatModel`：按 kind 键化推迟到第一个非 chat kind 落地。
- 重试**机制**（`RetryPolicy` + `RetryExecutors`）本就 kind 无关（分类器是注入的），不动。

### 测试与基线

- 新增 `ModelOptionTest`（7 条）+ agent kind 校验（1 条）：「mos4j-model」**148 用例**、`mos4j-agent` **207**；全仓 **980 用例**，**0 失败 / 0 错误**，7 跳过；`./mvnw verify` 绿。

---

## 未发布 —— `examples/model` 跟上装配面（2026-11-19）

> 动因：模型模块把「调用面之外」的东西攒齐了（retry / decorate / catalog / wire / kind 谱系 / 异步任务与产物），
> 而示例还停在「直连一个 `ChatModel`」。示例定位是**装配说明书**，装配面缺了就等于只教了一半。

### 新增

- **`ModelSurface`**（`examples/model`）：装配侧的六个真问题各一段可读代码——
  `registry()`（名字 → 工厂，未知名字 fail-closed）、`catalog(...)`（`ModelOption<ChatModel>` 带 kind / label）、
  `decorate(...)`（**Observation → Fallback → Retry → Timeout → 协议模型**，空参数 = 不装那一层）、
  `withCache(...)`（只缓存非流式成功，故**不进**默认链）、`awaitTerminal(...)`（宿主的轮询循环：刷新到终态或超时报错，
  `UNKNOWN` **不算**终态）、`requireArtifact` / `describe` / `promoteToDisk`（产物取用与**由宿主**落盘）。
- **`ScriptedTaskPoller`**：标注「本地替身，不是某个厂商的实现」；脚本用完即抛 `IllegalStateException`（不静默重复最后一步）。
- **`ModelExample.main` 收尾打印装配面**（目录 / 装饰 / 异步 / 产物四段），`assemble(...)` 改为走 `ModelRegistry`
  （未知协议 fail-closed 并列出已注册名字）。

### 测试与基线

- 新增 `ModelSurfaceTest` **13 条** + 原有 `ModelExampleTest` 6 条，`examples/model` 自 **6 → 19 条**；
  examples 侧 **32 → 45 条**（`-Pexamples`）/ **35 → 48 条**（`-Pexamples,mcp`）。
- 四套 reactor 复跑（2026-11-19）：默认 **980 / 0 / 0 / 7**、`-Pstarter` **1004**、`-Pexamples` **1025**、`-Pexamples,mcp` **1028**，均为 `0 失败 / 0 错误`。（下一节把 examples 侧推到 1046 / 1049。）
- 环境备注：本机沙箱禁写 `~/.m2`，`dependency:analyze` 本轮**未能执行**（不是无告警，是没跑成）；
  `@TempDir` 同样不可用，落盘用例写在 `target/model-surface-test/` 下并自行清理。

---

## 未发布 —— `examples/model` 变循环对话 + 配置收进 Java 常量（2026-11-19）

> 动因：纯模型示例只跑「一个问题」看不出「状态归宿主」到底长什么样；而配置散在
> `ModelExample.PROTOCOL` 与注册表的字面量里，换模型要翻代码找字符串。

### 新增

- **`ModelChatLoop`**（`examples/model`）：循环对话里**宿主自己那半边**——历史是一个列表，
  每轮 `user` + `assistant` 整段带上重发。三条口径：**失败不进历史**（抛异常就什么都不追加，
  宿主可原样重问）、**空回答不算一轮**（既无正文也无工具调用时抛错且不追加，否则下一轮
  请求会带着一条空 assistant 消息）、**历史不可变出去**（`history()` 返只读副本）。
  `reset()` 保留系统提示词（它是装配的一部分，不是对话的一部分）。
- **`ModelExample --loop`**：交互模式，`/exit`·`/quit`·EOF 退出，`/reset` 清历史，
  `/history` 报条数与轮数；**单轮失败不带走整个进程**（打印原因 + 根因，继续读下一行）。
  `runLoop(model, reader, out)` 的输入输出都是入参，用例不开真终端。
- **`ModelConfig`**（`examples/model`）：配置全部是 Java 常量——协议、三方言的
  密钥 / 基址 / 模型名、环境变量名（唯一真源）、缺省模型名、系统提示词、超时、
  循环命令词与提示符、**循环是否流式（`STREAM_IN_LOOP`）**。取值顺序：**常量 → 同名环境变量 → 协议缺省**。
  密钥常量默认留空（写进源码会跟着 git / jar / 日志传播）；`Provider.toString()` **给密钥打码**。
  `ModelSurface.registry()` 的缺省模型名改为引用 `ModelConfig.DEFAULT_*_MODEL`（去掉字面量副本）。
- **循环对话可走流式**：`STREAM_IN_LOOP = true` 时 `runLoop` 走 `ModelChatLoop.askStream`，
  增量实时打到**注入的** `PrintStream`（不是 `System.out`——否则终端看着正常、用例里一个字都没有）；
  **模型不支持流式时自动退回非流式**，并在开头打一行 `[模式]` 说清是哪一种（不静默换挡）。

### 测试与基线

- 新增 `ModelConfigTest` **8 条**（三档取值顺序 / 常量空时用环境变量 / 只剩缺省 /
  各方言读各自的环境变量名 / 空白同于未设 / 密钥不外泄 / 未知协议 fail-closed / 装配入口同源）
  + `ModelChatLoopTest` **13 条**（逐轮历史 / 副本与轮数 / reset 留提示词 / 空提示词不带 system /
  失败不改历史 / 空正文不算一轮 / 空问题直接拒 / 流式也进历史 / 命令词与 EOF /
  单轮失败不中断 / 流式增量进注入的流且不重复 / 不支持流式时退回非流式），
  `examples/model` 自 **19 → 40 条**；examples 侧 **45 → 66 条**（`-Pexamples`）/
  **48 → 69 条**（`-Pexamples,mcp`）。
- 四套 reactor 复跑（2026-11-19）：默认 **980 / 0 / 0 / 7**（116 个测试类）、`-Pstarter` **1004**、
  `-Pexamples` **1046**、`-Pexamples,mcp` **1049**，均为 `0 失败 / 0 错误`。（本节之后又收掉了 chat 示例里的异步/产物演示，见下。）
- 真实端点验证：本地起了一个假 OpenAI 端点（`HttpServer` 脚本）跑 `--loop`，
  服务端逐轮收到的消息条数为 2 → 4 → 6（system 只一条、assistant 原样带回）；
  连不上的端点走「这一轮失败 + 根因 `ConnectException`，历史未改动」路径。

---

## 未发布 —— 收掉 chat 示例里的异步任务 / 产物演示（2026-11-19）

> 动因：那两个底座（`TaskHandle` / `TaskStatus` / `TaskPoller` + `Artifact`）服务的是
> 图像 / 视频生成、文档解析这类 kind，而 **chat 是同步的「一次请求换一次响应」**，
> 没有任务号、没有轮询。在 chat 示例里演一段假状态转移 + 一张编造的 4 字节 PNG，
> 恰好违反本示例自己写的「不假装它们能跑」。

### 删除

- **`ModelSurface` 去掉 `awaitTerminal` / `requireArtifact` / `describe` / `promoteToDisk`**，
  类注释从「四件事」收为「两件事」（装配 + 横切能力），并说明为什么只有两件。
- **删掉 `ScriptedTaskPoller`**（它只服务那段演示）；
- **`ModelExample.printAssembly` 去掉 `[异步]` / `[产物]` 两段**（含编造的 `fakePng` 字节）；
- **删掉 `ModelSurfaceTest` 的 5 条异步/产物用例**——那些语义由 mos4j-model 自己的
  `TaskHandleTest`（9 条）/ `ArtifactTest`（9 条）守，在示例里再抄一遍只是重叠覆盖。

### 测试与基线

- `ModelSurfaceTest` **13 → 8 条**，`examples/model` **40 → 35 条**；examples 侧
  **66 → 61 条**（`-Pexamples`）/ **69 → 64 条**（`-Pexamples,mcp`）。
- 四套 reactor 复跑（2026-11-19）：默认 **980 / 0 / 0 / 7**、`-Pstarter` **1004**、
  `-Pexamples` **1041**、`-Pexamples,mcp` **1044**，均为 `0 失败 / 0 错误`。
- 主程序实跑确认输出只剩 `[能力]`、`[非流式]`、`[流式]`、`[多轮]`、`[目录]`、`[装饰]`、`[循环]`。

### 留给以后的

异步任务与产物的真场景示例（提交 → 轮询 → 取产物）随第一个非 chat kind 落地时单独立模块；
届时复用同一套口径（刷新一次归框架、节奏与超时归宿主、产物不自己写文件）。

---

## 未发布 —— 模型装配单一真源（`model.assembly`）+ Describe 报提供方（2026-11-26）

> 动因：协议名、提供方 id、环境变量名、缺省模型名各有各的抄本（门面一份、CLI 的 `switch` 一份、
> starter 的变量名表一份、示例的 `ModelConfig` 又一份）。每一份都「看着对」，
> 但漂移的结果是「拿密钥打错的服务端」或「静默跑到别家模型上」。

### 新增：`net.hegq.mos4j.model.assembly`

- **`Protocol`**：协议枚举——提供方 id（`openai` / `anthropic` / `gemini`）、缺省模型名
  （`gpt-4o-mini` / `claude-sonnet-4-5` / `gemini-2.0-flash`）、环境变量名（`name() + "_API_KEY"` 等）
  都从它派生；`fromId(String)` 大小写不敏感，未知协议 **fail-closed** 并列出支持的名字。
- **`ProviderConfig`**：跨协议共通的三个值（`api_key` / `base_url` / `model`），Map 双向转换，
  空值不写进配置表，`toString()` 给密钥打码。
- **`ChatModels`**：`of(Protocol, ProviderConfig)` 装裸模型、`ofGemini(config, requireFinish)` 单独开逃生阀口、
  `standardRegistry()` 产出三协议标准注册表。
  另有**按协议的专用入口**：`ofOpenAI` / `ofAnthropic` / `ofGemini` 返回**具体类型**
  （协议在编译期定死时用：名字直白，协议专属能力不用强转）；泛型 `of` 服务「协议来自配置 / 注册表」的场景。
- **分工写进类型里**：模型域**不读环境变量、不要求密钥、不装装饰器**；
  这些是宿主策略（`Mos4j.defaultModel` / starter）。工厂替宿主开横切能力，
  就会出现「一次输入多次调用」而审计里看不出来。

### 变更

- **`ChatModel.provider()`**（缺省方法）：标准方言模型报协议 id；`ChatModelDecorator` /
  `RetryingChatModel` / `SwitchableChatModel` 透传；`GeminiChatModel` 补 `requireFinish()` 读回。
- **`Agent.describe().modelProvider()` 改口径**：从「实现类名」（`OpenAiChatModel`）改为
  「提供方 id」（`openai`）。套了重试 / 超时 / 观测之后类名会变，提供方不会；
  宿主自带的模型没有协议概念，仍报自己的类名。
- **门面 `Mos4j.Protocol` 变适配层**：每个常量绑着 `assembly.Protocol` 的同一个枚举值
  （`toProtocol()` / `fromProtocol(...)` / `fromId(...)` / `ids()`），不再是一份独立清单；
  `Mos4j.defaultModel(...)` 保留环境变量兜底、密钥校验与 Gemini `requireFinish` 语义，内部委托 `ChatModels`。
- **CLI**：`--protocol` 改走 `Protocol.fromId(...)`，未知协议报「未知协议 + 支持清单」。
- **Spring Starter**：`apiKeyEnvNames()` / `environmentSnapshot()` 遍历协议枚举取变量名
  （不再写死三行）；缺密钥报错里的协议名改用 `id()`。
- **`examples/model`**：`ModelSurface.registry()` 委托 `ChatModels.standardRegistry()`（去掉自建注册表）；
  `ModelConfig` 的 `ENV_*` / `DEFAULT_*_MODEL` / `PROTOCOLS` / `PROTOCOL` 改为引用 `assembly.Protocol`；
  未知协议仍报 `IllegalStateException`（示例自己的文案）。
- **注意**：`ModelConfig.DEFAULT_OPENAI_MODEL` 从本机网关名 `qwen3.8-27b` 改回框架缺省 `gpt-4o-mini`——
  示例不再持有一份平台特定的副本。`ModelDemo` 里的一次性网关凭据原样留在该文件，未扩散到框架代码 / 文档 / 日志。

### 测试与基线

- 新增 `AssemblyTruthTest` **24 条**（模型域：协议清单 / 变量名 / 缺省模型名 / `fromId` fail-closed /
  配置键往返与空值 / 密钥打码 / 三协议裸模型与 `provider()` / 三个专用入口与泛型入口装配一致 /
  缺省模型名真的进请求体（本地假端点）/ Gemini 逃生阀读回 /
  标准注册表名字与未知名字 fail-closed / 注册表不装装饰器），
  model **148 → 172**。
- 新增 `Mos4jAssemblyTest` **12 条**（门面协议与模型域一一对应 / `fromId` / 环境变量兜底落到请求 /
  缺密钥报变量名 / Gemini 逃生阀真的传到模型 / 非 Gemini 报错 / Describe 报 provider id 且装饰器不改它 /
  宿主自带模型报自己类名）+ `MainTest` 未知协议 1 条，agent **207 → 220**。
- `Mos4jProtocolKnobsTest` 的 Gemini 断言从「类名含 Gemini」改为「provider id 恰为 `gemini`」（口径收紧）。
- 四套 reactor 复跑（2026-11-26）：默认 **1017 / 0 / 0 / 7**、`-Pstarter` **1041**、
  `-Pexamples` **1078**、`-Pexamples,mcp` **1081**，均为 `0 失败 / 0 错误`。
- 环境备注：本机沙箱禁写 `~/.m2`，`dependency:analyze` 仍未执行（不是无告警，是没跑成）。

---

## 未发布 —— 模型族扩展第 2 批：`Model` 薄接口 + 按 kind 分表 + 嵌入 / 重排序（2026-11-30）

> 动因：模型域至今只有 chat 一族，而宿主最常要的第二族是 **embedding**。
> `ModelKind` / `Artifact` / `TaskHandle` / `Usage` 这些跨 kind 底座已经在了——
> 缺的是**契约、方言格与装配面**。本批按生命周期形状分批（一次 JSON 同步 → 二进制进出
> → 异步状态机 → Realtime），风险不叠加。

### 新增：跨族公共面

- **`net.hegq.mos4j.model.Model`**：跨族最小公共面——**只有 `provider()` 一个方法**
  （「跟谁说话」）。`ChatModel` / `EmbeddingModel` / `RerankModel` 都挂在它下面。
  - 不放 `capabilities()`：能力位是 chat 协议内部概念，搬上去等于宣称「embedding 也支持 STREAMING」。
  - 不做统一调用面：各族形状不同，硬凑只能退化成 `Object call(Object)`。
  - **方法数有守护**：`ModelContractTest` 反射断言「只有一个方法」。
- **`ModelRegistry<T>`**（泛型化）+ **`Factory<T>`**：一张表只产一种族的模型。
  `ChatModels.standardRegistry()` 改返回 `ModelRegistry<ChatModel>`。
- **`ModelRegistries`**：按 kind 分表的容器（`put` / `registry(kind, Class)` / `create(kind, …)`）。
  - 跨表一次只能拿 `Model`；要具体类型就取回**有类型**的那张表（编译期保证）。
  - **不做大表 `create → Object`**：那张表的错全靠强转到运行时才炸。
  - 两张表的 `names()` 互不可见（跨族同名不互相污染）。
- **`ModelOption.embedding(...)`**：目录项的 kind 与句柄由工厂方法保证一致。

### 新增：嵌入族（`net.hegq.mos4j.model.embedding`）

- **`EmbeddingModel`**（同步一次 JSON；无流式、无 `capabilities()`）、
  **`EmbeddingRequest`**（`inputs` / `dimensions` / `encodingFormat`）、
  **`EmbeddingResponse`**（`vectors` / `usage` / `model`）。
  - 向量与输入**按下标一一对应**（服务端乱序时按 `index` 归位——错配是静默的）。
  - `dimensions` **透传**（Matryoshka 截断在服务端做），**本地不截断**。
  - 空 / 空白输入 fail-closed；**零维向量 = 坏响应** → `EmptyResponseException`。
  - 用量复用 `Usage`（输出侧恒为 0），**不造 `EmbeddingUsage`**。

### 新增：重排序族（`net.hegq.mos4j.model.rerank`）

- **`RerankModel`** / **`RerankRequest`**（`query` / `documents` / `topN`）/
  **`RerankResult`**（`index` / `score` / `document`）/ **`RerankResponse`**。
  - 结果**必带原始下标**：宿主靠它把分数贴回自己的候选数组（按文本反查会在重复文本上错）。
  - **降序是契约**：构造时排好（同分保持原顺序）。
  - 与 embedding 分开：两者都是「一次 JSON 同步」，但语义不同（向量与查询无关，分数相对查询）。

### 新增：方言格与装配面

- **`assembly.ModelSupport`**：方言 × kind 支持矩阵的唯一真源
  （`dialects` / `kinds` / `supports` / `require` / `matrix`）。
  未支持的组合**装配期就报错**并打出整张矩阵（不是运行时 404）。
- **`Protocol`**：缺省模型名改按 kind 分组（`defaultModel(ModelKind)`；`defaultModel()` = CHAT），
  `OPENAI` 同时提供 `EMBEDDING`（`text-embedding-3-small`）。
  **枚举只收有 chat 面的方言**——`cohere` 只有 rerank 面，不进枚举（门面是「按协议装 chat 模型」）。
- **`protocol.openai.OpenAiConnection`**：方言级连接面（鉴权 / 基址 / 超时 / 附加头）。
  这是「第二个 kind 落地后」才定形的共享面（模型名不进共享面）。`OpenAiConfig` 改为委托它
  （公开签名不变，源码兼容）。
- **`protocol.openai.embedding.OpenAiEmbeddingModel`**：`/embeddings` 适配器
  （`float` 与 `base64` 两种线格式、`dimensions` 透传、按 `index` 归位、条数对不上直接失败）。
- **`protocol.cohere.rerank.CohereRerankModel`**：Cohere 风格 `/rerank` 适配器
  （结果降序 + 原始下标、`top_n` 透传且本地再截一次、计费单位 / token 两种用量口径）。
  **不塞进 `protocol.openai`**：OpenAI 没有官方 rerank 口径，事实兼容面是 Cohere 风格。
- **`assembly.EmbeddingModels`** / **`assembly.RerankModels`**：按族分文件的装配面
  （不做全 kind 巨型 `switch`——各族构造参数不同）。
- **`examples/embedding`**：第一个非 chat kind 的示例模块（批量顺序 / 维度 / 下标映射 / 失败分类）。

### 测试与基线

- 「mos4j-model」新增 `ModelContractTest` 4 / `ModelRegistriesTest` 6 / `ModelSupportTest` 10 /
  `EmbeddingContractTest` 9 / `RerankContractTest` 6 / `OpenAiEmbeddingModelTest` 12 /
  `CohereRerankModelTest` 10 / `EmbeddingAssemblyTest` 8 条，model **172 → 237**；
- 「mos4j-example-embedding」新增 `EmbeddingExampleTest` 4 条（替身模型，不碰网络）；
- 四套 reactor 复跑（2026-11-30）：默认 **1082 / 0 / 0 / 7**、`-Pstarter` **1106**、
  `-Pexamples` **1147**（示例自身 65 条）、`-Pexamples,mcp` **1150**，均为 `0 失败 / 0 错误`；
  默认 reactor 仍**恰为六个模块**。

---

## 未发布 —— 模型族扩展第 3 批：二进制进出——语音合成 / 语音识别 / 文件解析（2026-11-30）

> 动因：嵌入那一族是「一次 JSON 同步」。这一族是**另一种形状**：请求或响应里带**字节**。
> 风险不在协议，在数据形态——大二进制不能进请求对象，二进制响应不能靠 JSON 信封包一层。

### 新增：公共底座

- **`net.hegq.mos4j.model.Source`**（sealed）：`InMemory(byte[], mediaType)` /
  `OnPath(Path, mediaType)` / `OnUrl(URI, mediaType)`——与 `Artifact` 对偶的**输入侧**。
  - **框架不读宿主文件系统**：`OnPath` 只是宿主显式递进来的引用。
  - **禁走 base64 塞进 `ContentPart`**：内存翻倍，审计日志还会把字节序列化成巨串。
  - `InMemory` 构造即拷贝；`toString` 只报类型与长度（不进日志）；空内容 fail-closed。
- **`BinaryStreamEmitter`**：`emit(byte[] chunk)`（不复用 `StreamChunk`——那是 `String delta`）。
- **`transport.HttpTransport` 增 `sendBinary` / `sendMultipart`** +
  **`transport.MultipartBody` / `MultipartPart`**：
  **鉴权头、超时、取消三件事只在这一层实现一次**；文件名清洗（不带路径分隔符与控制字符）。
- **`transport.HttpResponseBody` 增 `headers`**（响应头：有的协议把轮询地址放在头里），
  旧的两参构造保留（源码兼容）。

### 新增：三族契约

- **语音合成（`model.speech`）**：`SpeechModel.synthesize(SpeechRequest) → Artifact`、
  `SpeechRequest(text, voice, format, speed)`。
  产物一律 `Artifact.InMemory`（**落盘归宿主**）；文本与音色非空；SSE 音频块走 `BinaryStreamEmitter`。
- **语音识别（`model.asr`）**：`TranscribeModel.transcribe(Source) → Transcript`、
  `Transcript(text, usage, segments)`、`Segment(startSeconds, endSeconds, text)`。
  上传走 multipart（**字节原样传**）；服务端不给时间戳就空列表（不编时间戳）。
- **文件解析（`model.file`）**：**异步**——`FileModel.submit(Source)` /
  `FileModel.refresh(FileHandle)`、`FileHandle(taskId, status, document, errorMessage)`、
  `ParsedDocument(blocks, usage)`、`Block(type, text, page)`。
  - **与原计划不同**：原计划写同步 `parse(Source) → ParsedDocument`；真实的文档解析协议
    几乎都是「提交 → 排队 → 解析 → 取结果」（大 PDF 要几十秒到几分钟）。做成同步调用，
    等于在框架里塞一个隐式轮询循环——而「等多久」「查不动了怎么办」是宿主该决定的事。
    于是只给「提交」与「刷新一次」。
  - **`FileHandle` 不是 `TaskHandle`**：`TaskHandle` 装的是**二进制产物**，
    解析结果是**结构化文本**（块 + 页码）——塞进 `Artifact` 就等于拍平成 JSON 字节，
    恰好丢掉这一族承诺保留的结构。规则与 `TaskHandle` 一致（任务号必有 / 失败必带原因 /
    成功不带原因）。
  - 块**保留页码**；服务端没给页码时 `page` 为 `null`（不编页码）；表格另算一块。

### 新增：方言格与装配面

- **`protocol.openai.speech.OpenAiSpeechModel`**（`/audio/speech`，二进制响应体直通，
  不包 JSON 信封）与 **`protocol.openai.asr.OpenAiTranscribeModel`**（`/audio/transcriptions`）。
- **`protocol.azure.document.AzureDocumentModel`**：Azure 文档智能方言
  （`documents:analyze` → `202` + 响应头 `Operation-Location` → 轮询地址）。
  - **任务号就是轮询地址**（带版本号与结果 id，自己拼地址会在版本升级时错）。
  - 状态映射不猜：`notStarted/running/succeeded/failed/canceled` 之外的取值一律 `UNKNOWN`。
  - 密钥打码；框架不读环境变量、不强制密钥。
- **`assembly.SpeechModels` / `TranscribeModels` / `FileModels`**：按族分文件的装配面。
- **矩阵新增一格**：`azure-doc` → `FILE`（`ModelSupport` 仍是唯一真源，未支持组合装配期报错）。

### 新增：示例

- **`examples/speech`**：语音与文档示例（合成产物落盘 / 转写上传 / 文件解析的宿主轮询循环）。

### 测试与基线

- 「mos4j-model」新增 `SourceTest` / `SpeechAssemblyTest` / `OpenAiSpeechModelTest` /
  `OpenAiTranscribeModelTest` / `AzureDocumentModelTest` / `MultipartTest` 等用例；
- 「mos4j-example-speech」新增 `SpeechExampleTest` 4 条（替身模型，不碰网络）。

---

## 未发布 —— 模型族扩展第 4 批：图像 / 视频的异步任务（2026-11-30）

> 动因：这一族没有「一次请求一次响应」的形状——提交后要等，可能失败，
> 成功后拿到的是一个**远端产物**。这里同时要定两件事：**状态机**与**产物落在哪**。

### 新增：契约与底座

- **`model.image.ImageModel`** / **`model.video.VideoModel`**：都 `extends Model, TaskPoller`
  （提交与刷新是同一个对象的两个动作——任务号与查询端点同源）。
  `ImageRequest(prompt, size)` / `VideoRequest(prompt, size, durationSeconds)`。
- **`TaskUpdate(handle, progressPercent)`** + **`TaskPoller.refreshDetailed`**（缺省方法）：
  **没取得进度就是 `null`**——用 `0` 冒充「刚开始」会把「服务端没报进度」说成「0% 完成」。
  `TaskHandle` / `TaskStatus` **不改**。
- **`TaskWatcher.poll(poller, handle, policy, token)`** + **`PollingPolicy`**：
  把「退避 / 总超时 / `UNKNOWN` 不算终态 / 终态必带原因」四条每家都会重写一遍的逻辑收成工具。
  - **默认不装**：宿主显式调用才用（框架不替宿主决定「等多久」）。
  - **总超时抛 `ModelTimeoutException`**（不是返回 `FAILED` 句柄）：
    「没等到」与「服务端说失败了」是两件事。
  - **取消抛 `CancellationException`**：取消后不得把任务报成 `FAILED`（`CANCELED` ≠ 失败）。
- **`ArtifactSink` SPI**：`Artifact store(Artifact)` → 返回 `Artifact.OnDisk`。
  - **框架只产 `Artifact.InMemory`**（含远端下载的字节），**不替宿主写盘**。
  - **框架不替宿主下载 URL**：落盘由宿主的 sink 决定何时下载、下载到哪。

### 新增：方言格与装配面

- **`protocol.dashscope.image.DashScopeImageModel`** / **`protocol.dashscope.video.DashScopeVideoModel`**：
  百炼原生方言（**独立连接面**，不复用 OpenAI 兼容模式）。
  - 端点：`/services/aigc/text2image/image-synthesis`、
    `/services/aigc/video-generation/video-synthesis`、查询 `/tasks/{task_id}`。
  - 缺省模型名：图像 `wan2.2-t2i-plus`、视频 `wan2.6-t2v`。
  - 状态映射、失败原因（服务端没给就说「服务端未给原因」）、产物 URL 下载、
    媒体类型识别、HTTP 状态码穿透。
- **`assembly.ImageModels` / `assembly.VideoModels`**：装配面（矩阵新增 `dashscope` → `IMAGE` / `VIDEO`）。

### 新增：示例

- **`examples/media`**：图像与视频示例（提交 → 等 → 宿主 sink 落盘；**不再编造 PNG**）。

### 测试与基线

- 「mos4j-model」新增 `TaskWatcherTest` / `ImageVideoAssemblyTest` / 百炼适配器用例等；
- 「mos4j-example-media」新增 `MediaExampleTest` 5 条（替身模型，不碰网络）。

---

## 未发布 —— 模型族扩展第 5 批：Realtime 双向交互（2026-11-30）

> 动因：Realtime 没有「一次请求一次响应」的形状——它是一条**常开的双向通道**。
> 塞进 chat 的 `Request`/`Response` 会同时破坏重试语义与缓存语义，所以它是**独立传输面**。

### 新增：契约与传输面

- **`model.realtime`**：`RealtimeModel.open(RealtimeOptions, ct)` → `RealtimeSession`
  （`send` / `receive(timeout)` / `isOpen` / `close`）、`RealtimeOptions`
  （`model` / `voice` / `instructions` / `inputFormat` / `outputFormat`）、`AudioFormat`。
  - **显式声明不参与重试与缓存**：Realtime 会话**不装**重试 / 降级 / 超时装饰器
    （重发一半的对话比失败更糟）。
  - **`receive(timeout)` 返回 `null` 表示超时**（不是抛异常）：超时是正常情况。
- **事件与帧分层**：`RealtimeEvent`（`TextInput` / `AudioInput` / `TextOutput` / `AudioOutput` /
  `Failure` / `Closed` / `Raw`）是语义事实；`RealtimeFrame`（文本帧 / 二进制帧）是传输事实。
  - **未知事件不丢**：`RealtimeEvent.Raw` 原样保留 JSON。
  - **音频增量不打印**：`toString` 只报字节数。
- **`RealtimeTransport` SPI** + **`JdkWebSocketTransport`**（JDK 客户端，零第三方依赖）：
  宿主有自己的长连接池 / 代理 / 鉴权网关时，换实现即可，语义层不动。
- **`protocol.openai.realtime.OpenAiRealtimeModel`**：OpenAI Realtime 方言
  （`wss://api.openai.com/v1/realtime?model=…`，缺省模型 `gpt-realtime`）。
  - 连上先发 `session.update`（会话配置由宿主给）。
  - 文本 / base64 音频输入；服务端音频 / 转写 / 错误翻译成事件；
    **不认识的服务端事件原样透传**成 `Raw`。

### 新增：示例

- **`examples/realtime`**：实时双向示例（宿主自带**回环传输**跑用例，不碰网络；
  演示传输 SPI 可替换）。

### 测试与基线

- 「mos4j-model」新增 Realtime 契约 / 适配器用例；测试基座新增**手写 WebSocket 假服务端**
  （真实握手、掩码、分片——JDK 只有客户端，不引第三方库）；
- 「mos4j-example-realtime」新增 `RealtimeExampleTest` 5 条（回环传输，不碰网络）；
- 四套 reactor 复跑（2026-11-30）：默认 **1169 / 0 / 0 / 7**（core 20 / model **324** /
  runtime 99（7 跳过）/ tool 359 / session 147 / agent 220）、`-Pstarter` **1193**、
  `-Pexamples` **1248**（示例自身 **79** 条）、`-Pexamples,mcp` **1251**，
  均为 `0 失败 / 0 错误`；默认 reactor 仍**恰为六个模块**。

