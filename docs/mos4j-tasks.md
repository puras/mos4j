# MoS4J 任务列表

> **布局说明（2026-11-08）**：SDK 已从**十二模块**合并为**六模块**（`core` / `model` / `runtime` / `tool` / `session` / `agent`）。本文记录的是合并**之前**的批次状态，文中模块名保留当时的写法；现行布局见 [`README.md`](../README.md) 与 [`docs/contract/API.md`](contract/API.md)。

> 配套：[整体方案 `mos4j-port-plan.md`](mos4j-port-plan.md)（为什么这么设计）、[推进方案 `mos4j-execution.md`](mos4j-execution.md)（怎么推进）。
> 本文件是**执行清单**：可勾选、每条有产出物与验收。
> 路线已定：**A（全量 Java 移植）**，驱动力 = 团队技术栈（2026-11-03 拍板）。

---

## 0. 使用说明

**图例**：`[ ]` 未开始 · `[~]` 进行中 · `[x]` 完成 · `[!]` 阻塞（须写明卡在哪）

**字段**：
- **产出**：这项做完，仓库里多了什么（文件 / 模块 / 语料）。
- **验收**：怎么算做完（可机械判定优先——`mvn -q verify` 绿、语料比对通过）。
- **估算**：净开发人日（不含评审、联调、返工）。日历换算见 §8。

**纪律**（每条任务都适用）：
1. **先读契约再写码**：动某个机制前先读整体方案对应小节 + Go 侧对应文件。
2. **每条任务自带测试**：没有测试的任务不算完成（MoS 的不变式是**合入门**，不是愿望）。
3. **凡涉及不变式的改动，PR 描述必须勾选对应不变式 + 对应场景测试**（PR 模板强制）。
4. **拿不准机制怎么做 → 看 MoS 怎么做、为什么这么做**，不自创。自创必须登记（理由 + 风险 + 对位分析）。

---

## 1. 贯穿全程：工程基建（不单列人日，含在各里程碑内）

- [x] **T-INF.1** Maven 多模块骨架（父 POM + 13 个 artifactId + `maven-compiler-plugin` release 25 + `maven-surefire`）
  - 产出：`pom.xml`（父）、各模块 `pom.xml`、`.mvn/`、`mvnw`
  - 验收：`mvn -q verify` 全绿；`mvn dependency:tree` 运行时依赖只有 `jackson-databind` / `jackson-annotations` / `re2j`
  - **落地**：父 POM + 12 个 SDK 模块（13 个 artifactId 含父聚合）；`--release 25`；Maven Wrapper 3.3.4；运行时依赖实测只有 Jackson（databind/annotations/core）+ RE2J。
- [x] **T-INF.2** 依赖审计进 CI（禁 Spring/Guava/ORM/Lombok 进 SDK 模块）
  - 产出：CI 步骤或 `maven-enforcer-plugin` 规则
  - 验收：故意加一个违规依赖 → CI 红
  - **落地**：父 POM 的 `maven-enforcer-plugin`（`bannedDependencies`：Spring / Guava / Lombok / Hibernate / MyBatis / Logback / SLF4J）+ CI 的 C2b 步骤（12 模块 `dependency:analyze -Dmdep.analyze.failOnWarning=true`）。
    **负向验证**：往 `mos4j-policy` 临时加 `org.slf4j:slf4j-api` → 构建在 enforcer 处变红（`org.slf4j:slf4j-api:jar:2.0.13 <--- banned via the exclude/include list`），已回滚。
- [x] **T-INF.3** 模块边界检查（ArchUnit 或等价扫描）
  - 产出：`BoundaryRulesTest`
  - 验收：能力层 import 驱动层/装配层 → 测试红；`mos4j-session` 与 `mos4j-llm` 的**共享值类型是同一批类**（断言类身份）
  - **落地**：`mos4j-sdk/src/test/java/net/hegq/mos4j/arch/BoundaryRulesTest`（7 条；不用 ArchUnit——引依赖会破依赖纪律，用 JDK 自带文件扫描 + XML 解析实现同等门禁）。覆盖：①能力层不得 import 驱动层/装配层；②驱动层不得 import 装配层；③pom 依赖方向与分层一致；④协议层不得依赖日志层；⑤共享值类型（Message/Role/ToolCall/Usage/InputTokenDetails/OutputTokenDetails）全局恰好一份定义；⑥投影产出的就是协议层的 Message/ToolCall 类（类身份断言）；⑦共享词汇表只在 `mos4j-core`。
    **负向验证**：临时给 `mos4j-policy` 加驱动层依赖 + `import net.hegq.mos4j.driver.RunContext` → ②③两条规则同时变红并指到具体文件，已回滚。
- [x] **T-INF.4** PR 模板（不变式勾选 + 场景测试勾选 + 自创机制登记）
  - 产出：`.github/pull_request_template.md`
  - 验收：空模板 → 提交时缺勾选项被指出
  - **落地**：`.github/pull_request_template.md`（不变式勾选 + 场景测试 + 自创机制登记三段）
- [x] **T-INF.5** 贡献指南（语义对齐 MoS 的判定流程 / 不做什么 / 如何提 PR）
  - 产出：`CONTRIBUTING.md`
  - 验收：新人按指南能独立完成一个「照契约重写」任务
  - **落地**：`CONTRIBUTING.md`（语义重写口径 / 依赖纪律 / fail-closed / 字段名冻结 / PR 流程）
- [x] **T-INF.6** 公共 API 的 Javadoc 质量门（写「不这么做会出什么事」，不只写「这是什么」）
  - 产出：Javadoc 约定 + 抽查清单
  - 验收：抽查 10 个公共类型，Javadoc 含「为什么/后果」段
  - **落地**：Javadoc 约定写进 `CONTRIBUTING.md`；抽查 10 个公共类型（`CancellationToken` / `ToolArgs` / `SandboxedFs` / `ExecPath` / `Session` / `ReActDriver` / `RetryingChatModel` / `OpenAiChatModel` / `Mos4j` / `Cli`），均含「为什么/不这么做会出什么事」段。
- [x] **T-INF.7** CI 流水线（verify + 依赖审计 + 边界检查 + 字段名守护 + 场景测试）
  - 产出：CI 配置
  - 验收：故意改错一个事件字段名 → CI 红（**这是整个防漂移体系的核心门**）
  - **落地**：`.github/workflows/ci.yml`（JDK 25 矩阵）；C1 `verify` / C2a enforcer / C2b 依赖审计（12 模块）/ **C3 边界检查（单跑 `BoundaryRulesTest`）** / C4 字段名守护 / C5 场景语料 / C6 源码扫描。

---

## 2. J0 契约冻结 + 自建语料（~1 周）

**验收门 G0**：§2 的 G0 清单全部通过；`mvn -q verify` 在**空实现**下能跑。

> 定位（整体方案 §0.0）：参考实现，无跨语言对拍。L1 报文从 Go 测试字面量抄，期望值 Java 自算；L2/L3 Java 自建；无导出器。

- [x] **T0.1** 七条不变式契约定稿
  - 产出：`docs/contract/INVARIANTS.md`（每条：守住什么 / 不这么做会出什么事 / Java 侧约束 / 验证方式）
  - 验收：七条全覆盖，每条 ≥1 条后果说明 + ≥1 条验证方式；评审通过
  - 估算：1.5 人日 ｜ 依赖：无
  - **落地**：`docs/contract/INVARIANTS.md`（I1–I7，各含后果说明与验证方式）
- [x] **T0.2** 十个机制契约定稿
  - 产出：`docs/contract/MECHANISMS.md`（含整体方案 §2 表格 + 文案契约引用）
  - 验收：十条全覆盖；每条有「Java 侧保住的方式」与「怎么验证」
  - 估算：1 人日 ｜ 依赖：T0.1
  - **落地**：`docs/contract/MECHANISMS.md`（M1–M10）
- [x] **T0.3** 接口契约定稿（事件字段名表 + 关键类型签名 + 文案表）
  - 产出：`docs/contract/API.md`
  - 验收：字段名与静态抽取清单一致（T0.4 产出，不靠人眼）
  - 估算：1 人日 ｜ 依赖：T0.1
  - **落地**：`docs/contract/API.md`（含 §3.7 三协议 + 硬化 + 门面）
- [x] **T0.4** 字段名静态抽取 + 冻结清单（一次性，不随 Go 演进重抽）
  - 产出：`docs/contract/fieldnames.json`（从 Go 源码抽 `json:"..."` tag）+ `tools/fieldname-extract/`（脚本）
  - 验收：清单生成成功；冻结后变更走 PR 评审
  - 估算：0.5 人日 ｜ 依赖：无
  - **落地**：`docs/contract/fieldnames.json`（冻结清单，SHA-256 `fd7b6c81…`）；抽取脚本在 Go 仓库只读未获批时以手录 + 守护测试代替（诚实边界见 J6-STATUS §5）——**2026-11-06 授权后已用 Go 源码重跑一遍抽取并逐项比对**：75 条名单与 SHA 不变，发现 4 处漂移（Go 新增 `skill`/`description`/`dir` 三个技能字段、`callId` 的 `options` 过期），**名称不受影响**，明细见 `INVARIANT-TESTS.md` §3.5
- [x] **T0.5** L1 协议场景测试（报文照抄 Go 测试字面量，期望值 Java 自算）
  - 产出：`src/test/resources/llm/*.txt`（SSE 报文）+ 场景测试骨架（先标 `@Disabled`，实现后在 J1 点亮）
  - 用例：正常流 / **只发 message_stop** / **真截断** / thinking / 工具调用流 / usage 分项和=总计 / usage delta 赢过 start / OpenAI 分片累加 / OpenAI 只发 [DONE] / Gemini 流
  - 验收：每份报文与 Go 测试里的字面量一致；断言语义与 Go 测试一致（期望值 Java 算）
  - 估算：1 人日 ｜ 依赖：T0.3
  - **落地**：三协议语料 `mos4j-llm/src/test/resources/llm/{openai,anthropic,gemini}/*.sse` + `L1OpenAiScenariosTest`(5) / `L1AnthropicScenariosTest`(12) / `L1GeminiScenariosTest`(6)，`@Disabled` 已归零
- [x] **T0.6** L2 会话场景设计（Java 自建）
  - 产出：场景测试骨架 + 场景说明（正常多轮 / 含压缩 / 含审批 / 孤儿 turn / 孤儿 tool/call / 迭代压缩）
  - 验收：场景清单与整体方案 §6.2 一致
  - 估算：0.5 人日 ｜ 依赖：T0.3
  - **落地**：`docs/contract/L2-SCENARIOS.md`（16 条）
- [x] **T0.7** L3 决策场景设计（Java 自建）
  - 产出：场景测试骨架 + 场景说明（未知工具 / 守卫拒绝 / 载荷冻结违约 / 审批人工拒绝 / 无审批通道 ask / 参数非法 / 并发反序 / 错误只可加重）
  - 验收：拒绝文案断言照抄 §4.3 文案表
  - 估算：0.5 人日 ｜ 依赖：T0.3
  - **落地**：`docs/contract/L3-SCENARIOS.md`（D1–D4 段）
- [x] **T0.8** 字段名 Java 守护测试
  - 产出：`FieldNameContractTest`
  - 验收：序列化键集合与冻结清单一致；**故意改错一个 → 红 → 改回**
  - 估算：0.5 人日 ｜ 依赖：T0.4
  - **落地**：`mos4j-core/FieldNameContractTest` + `mos4j-session/EventFieldNameGuardTest`（双层守护：常量层 + 序列化层）
- [x] **T0.9** 不变式测试映射表（Go 测试 → Java 测试）
  - 产出：`docs/contract/INVARIANT-TESTS.md`
  - 验收：Go 侧每条不变式相关测试都有 Java 对应项；译不过来的写明原因
  - 估算：0.5 人日 ｜ 依赖：T0.1
  - **落地**：`docs/contract/INVARIANT-TESTS.md` + `INVARIANT-TEST-MAP.md`（无空项门）；Go 侧原测试名已于 2026-11-06 逐条补齐（137 个，机器复核全部存在）
- [x] **T0.10** 构建骨架 + CI 门接上（T-INF.1/2/3/7 的最小版）
  - 产出：空实现的 `mvn -q verify` 通过；CI 跑起来
  - 验收：`mvn -q verify` 绿；CI 门存在
  - **落地**：T-INF.1/2/3/7 已全部落地（含 C3 边界门与 CI 接线）
  - 估算：1 人日 ｜ 依赖：T-INF.1

**G0 验收清单**：
- [x] `mvn -q verify` 在空实现下绿（当前基线 **633 通过 / 7 跳过**，13 个 reactor 项全 SUCCESS；含按需 starter 为 **655/7**、含按需 MCP 为 **704/7**）
- [x] L1 报文已抄入测试资源；L2/L3 场景骨架就绪（`L1-SCENARIOS.md` / `L2-SCENARIOS.md` / `L3-SCENARIOS.md`）
- [x] 字段名守护测试能**发现**故意改错的字段名（`FieldNameContractTest` + `EventFieldNameGuardTest` 双层守护）
- [ ] D1/D2/D6 三份文档定稿并评审通过（**人工评审未记录**，见 J6-STATUS §5.5 诚实边界）
  - **评审辅助已备好并已预填**（2026-11-07）：`docs/contract/REVIEW-SHEET.md`——七条不变式 × 十机制 × 三协议口径 × **自创机制（含 J8 后的 SI-32/SI-33）** × **诚实边界** × G1–G6 里程碑门，逐行含「契约句 / 违反后果 / Java 落点 / 守护测试 / 机械门 / 判定」与签署栏；表内引用的 `类.方法` 已逐条核实在仓库中真实存在。
  - **争议点已拍板并实施**（2026-11-07，用户「全部接受建议」）：Q1–Q8 全部按建议落地（门面显式出口 / 装配期探测 / 动态写根 / `requireFinish` + `maxTokens`），Q3（Linux 默认不装配）与 Q8（`allowed-tools` 只诊断）维持现状并补文档；见 `docs/contract/REVIEW-QUESTIONS.md` 每条的「裁决与实施」栏。
  - **预填 ≠ 评审通过**：每条判定栏的 `✅ 预填` 只是机器可核 + 实现复核后的**建议**，签字栏仍需人逐行确认。**本项只差人签字，不差产物**。
  - **评审表已整理为最终可签版**（2026-11-07，按用户选择「自己逐行勾」）：表头加了「签字指引」（每节的勾选框含义、判「不通过」必须照抄契约句、预填 ≠ 签字）；§3 三协议口径加了稳定编号 **R1–R10**；§4 补齐了 **SI-32 / SI-33** 两条（此前只列到 SI-31，漏审）；§7 拆成 **§7.1 签字进度表**（83 条判定项 / 4 条已裁决 / 79 条待签）、**§7.2 签署栏**、**§7.3 未评审条目**（不勾的行必须列出来）。机器复核：表内 **34 条 `XxxTest.方法` 引用零缺失**、**17 条【代码】路径零缺失**。

---

## 3. J1 最小垂直切片（3–4 周）

**目标**：跑通一个「读文件 → 作答」的完整 turn；L1 + L2 场景测试通过。

- [x] **T1.1** `mos4j-llm` 共享值类型（Message / ToolCall / Usage / ContentPart）
  - 产出：`net.hegq.mos4j.llm.model.*`
  - 关键：`ToolCall.args` 保持 **String 原始 JSON 文本**（不解析成对象）；JSON tag 与冻结清单一致（照抄 Go）
  - 验收：T0.8 的字段名守护测试通过
  - 估算：1 人日 ｜ 依赖：T0.3
- [x] **T1.2** ChatModel 抽象（Capability / Request / Response / StreamChunk / ErrStreamTruncated）
  - 产出：`net.hegq.mos4j.llm.*`
  - 估算：0.5 人日 ｜ 依赖：T1.1
- [x] **T1.3** OpenAI 协议 DTO（请求 / 响应 / 流式事件）
  - 产出：`net.hegq.mos4j.llm.protocol.openai.*`
  - 估算：1 人日 ｜ 依赖：T1.1
- [x] **T1.4** OpenAI 非流式 `chat`
  - 验收：L1 语料的非流式用例通过
  - 估算：0.5 人日 ｜ 依赖：T1.3
- [x] **T1.5** OpenAI 流式 `chatStream`
  - 关键：`[DONE]` 结束标记判定；**`tool_calls.arguments` 按 index 累加后再解析**；截断 → `ErrStreamTruncated`；**结束原因为空 ≠ 截断**
  - 验收：L1 全部 OpenAI 用例通过
  - 估算：1.5 人日 ｜ 依赖：T1.3
- [x] **T1.6** usage 归一化（`freshInputTokens` 去缓存口径 / `cacheHitRatio` 分母用去缓存口径 / **分项和 = 总计**按各协议口径）
  - 验收：不变式测试「分项和 = 总计」绿
  - 估算：0.5 人日 ｜ 依赖：T1.4
- [x] **T1.7** 传输层（共享 HTTP envelope + 结构化 `StatusError` + 状态码穿透）
  - 估算：0.5 人日 ｜ 依赖：T1.2
- [x] **T1.8** `mos4j-tool`：Tool 接口 + Registry + Schema 生成
  - 关键：`@ToolParam(desc, required)` + 反射，**注册时缓存**；`required` **只由显式声明决定**；反射失败 **fail-closed 报错**，不静默生成空 schema；支持直接给 Schema（Map）
  - 验收：守护测试——① 无 `title`/`$defs` ② 连续两轮 `List()` 不再反射 ③ 反射失败 → 注册抛错
  - 估算：1.5 人日 ｜ 依赖：T1.1
- [x] **T1.9** 参数容错解析（模型偶发输出 `{…}{…}` 拼接 → 合并顶层对象）
  - 估算：0.5 人日 ｜ 依赖：T1.8
- [x] **T1.10** `mos4j-session` 事件 DTO + **手写 Jackson Serializer**
  - 关键：Go 的 `omitempty` 对 int 0 也省略 → Jackson `NON_EMPTY` 不等价 → **必须手写**（`Event` / `ToolResult` / `Approval` / `Compaction` / `Usage` / `UsageDetails`）
  - 验收：守护测试——`turn=0` 的事件序列化后**不含** `turn` 键；空 `details` 不出现
  - 估算：1.5 人日 ｜ 依赖：T1.1
- [x] **T1.11** Session（`append` fail-fast / `events` / `messages` / `view` / `nextTurn` / `totalUsage` / `contextTokens`）
  - 关键：**落盘失败 → 事件不进内存**（顺序不能反）
  - 验收：写失败测试——持久化抛错 → `append` 抛错且 `events()` 不含该事件
  - 估算：1.5 人日 ｜ 依赖：T1.10
- [x] **T1.12** JSONL Persistence + `Restore` + 孤儿 turn 修复
  - 关键：Jackson 默认不转义 HTML（对齐 Go 的 `SetEscapeHTML(false)`）；尾部半行丢弃；中段损坏报错
  - 验收：孤儿 turn → `Restore` 后合成 `turn/end{interrupted}`
  - 估算：1 人日 ｜ 依赖：T1.11
- [x] **T1.13** 投影自愈（`projectSeq` + 合成中断回执）
  - 关键：合成回执**按声明序补在首个非 tool/result 事件之前**，序号继承声明它的 assistant 事件；**日志不动**
  - 验收：L2 场景全绿（含孤儿 tool/call 用例）
  - 估算：1 人日 ｜ 依赖：T1.11
- [x] **T1.14** `mos4j-driver`：`LoopDriver` 接口 + `RunContext` + 决策器（planner）
  - 估算：0.5 人日 ｜ 依赖：T1.1
- [x] **T1.15** ReAct 驱动
  - 关键：事件序列 `turn/start → user → (assistant → tool/call* → tool/result*)* → assistant → turn/end`；**先全部落 tool/call 再执行**；截断工具调用 fail-closed 拒绝；连续相同调用提醒；能力缺口 fail-closed 且**不写 assistant 事件**
  - 验收：端到端测试——「读文件 → 作答」一个 turn 完整跑通
  - 估算：1.5 人日 ｜ 依赖：T1.11, T1.14
- [x] **T1.16** `mos4j-execpath`：preflight / dispatch / finalize + `Outcome`
  - 关键：**回填序 = 调用序**；错误即结果（不返回 error）；逐条独立裁决；注册表为 nil 整批判失败不 panic
  - 验收：并发组内反序完成 → 输出顺序 == 调用顺序
  - 估算：1.5 人日 ｜ 依赖：T1.8
- [x] **T1.17** `Config` / `Agent` / `Describe()` 快照（**落在 `mos4j-driver` 的 `net.hegq.mos4j.agent`**，见整体方案 §3.1 特例 4）
  - 关键：`Describe()` 写明**装了什么 + 没装什么**
  - 估算：1 人日 ｜ 依赖：T1.15, T1.16
- [~] **T1.18** L1/L2 场景点亮 + 端到端回归
  - 验收：**OpenAI L1 全部 + L2 除压缩器相关外全部**场景通过（口径见 G1 清单）
  - 现状（2026-11-05）：OpenAI L1 5/5 + 语料完整性 2 条绿；Anthropic 10 / Gemini 4 仍 `@Disabled`（**明确留到 J6**，不再计入 J1 门）。L2 13/16；L2-9/11/12 依赖压缩器（J4）。端到端 1/1。详见 `docs/contract/J1-STATUS.md`
  - 估算：1 人日 ｜ 依赖：T1.5, T1.13, T1.17

**G1 验收清单**（现状：2026-11-05；**G1 人工评审未做**）：
- [x] 一个完整 turn 端到端跑通（读文件 → 作答）——`mos4j-driver` 的 `EndToEndTurnTest`。**口径（2026-11-05 维护者拍板）**：J1 的「读文件」允许用**测试内工具**验收，生产级文件工具属 **J3 的 T3.11**（jail 双校验 + 写前观察门），不在 G1 门内
- [x] L1 全绿——口径（2026-11-05 维护者拍板）：**G1 的「L1 全绿」= OpenAI L1 全绿**（5/5）+ 语料完整性 2 条；**Anthropic / Gemini 的适配器与 L1 场景明确留到 J6**（T6.1–T6.3），G1 不再因这 14 条跳过而挂起
- [~] L2 全绿——13/16；缺 L2-9/11/12（依赖压缩器，属 J4）；「压缩遮蔽」「合成中断回执」已绿
- [x] 依赖审计只有 3 个运行时依赖——2026-11-05 重跑 `dependency:tree -Dscope=runtime`：全 reactor 外部依赖只有 `jackson-databind` / `jackson-annotations` / `re2j`（+ databind 传递的 jackson-core）

---

## 4. J2 安全纵深（2–3 周）

**目标**：载荷冻结、双轨制、fail-closed 全部有测试；L3 场景测试通过。

- [x] **T2.1** HookBus（waterfall：注册顺序逐层委托 / 短路 / 替换；执行前快照链；`ErrNilHookEvent`；未表态 = allow）
  - 验收：钩子返回 `(null, null)` → 显式报错，链不崩
  - 产出：`mos4j-hook` 的 `HookBus` / `HookEvent` / `HookRejectedException`
  - 证据：`HookBusTest`（8 条：顺序 / 短路 / 替换 / null 显式报错 / 拒绝传播 / 坏插件转拒绝 / 快照独立）
  - 估算：1.5 人日 ｜ 依赖：T1.1
- [x] **T2.2** GuardBus（serial 单调：首个拒绝即整体拒绝并短路）
  - 关键：**GuardBus 与 HookBus 的 API 互不出现对方类型**（结构性保证「钩子无法绕过守卫」）
  - 产出：`GuardBus` / `GuardEvent` / `GuardDecision`（ALLOW / DENY / ASK / CANCEL）
  - 证据：`GuardBusTest`（7 条）+ `DualTrackStructureTest`（3 条：类型不同 + 双向不出现对方类型）
  - 估算：1 人日 ｜ 依赖：T1.1
- [x] **T2.3** 载荷冻结（preflight + execute 两处校验）
  - 关键：钩子改写 name/args/id 任一 → 该调用被拒，理由含「载荷冻结」
  - 验收：L3「载荷冻结违约」场景通过（理由与 §4.3 一致）
  - 产出：`ExecPath` 的 preflight 冻结检查 + execute 前二次校验
  - 证据：`ExecPathSecurityTest.l3_3_*`（4 条：三个字段各一条 + 违约不执行）
  - 估算：1 人日 ｜ 依赖：T2.1, T1.16
- [x] **T2.4** 策略层（名字级）：`Allow`/`Deny` 名单 + `*` 通配（整串锚定）+ 空集全禁 + `Visible` 与 `Check` 同一份名单
  - 关键：`Deny` 优先；`Allow` **未配置 = 不限制**，配置了空集 = **全禁**（两个不同的空语义）
  - 产出：`mos4j-policy` 的 `ToolNamePolicy`（RE2J，整串锚定）
  - 证据：`ToolNamePolicyTest`（8 条）
  - 估算：1.5 人日 ｜ 依赖：T2.2
- [x] **T2.5** 策略层（参数级）：`ParamPolicy` + 三档裁决（allow/deny/ask）+ **只读载荷快照** + 参数解析失败 = 拒绝
  - 产出：`ParamPolicy`（三档裁决取最严；默认规则只作用于无单独规则的参数）
  - 证据：`ParamPolicyTest`（10 条）
  - 估算：1.5 人日 ｜ 依赖：T2.2
- [x] **T2.6** 人工审批：四档结果（approved/rejected/cancelled/unavailable）+ `Answerer` + `Service`
  - 关键：**未装配 Answerer → ask 降级为拒绝**（fail-closed，不「先执行再问」）；批准**只对本次调用生效**（不缓存）；通道报错 ≠ 人拒绝（归一到 unavailable 但带原因）
  - 产出：`mos4j-hook` 的 `ApprovalChannel` / `Answerer` / `ApprovalService`；`mos4j-core` 的 `ApprovalRequest` / `ApprovalResult` / `ApprovalOutcome`
  - 证据：`ApprovalServiceTest`（5 条）+ `ExecPathSecurityTest`（通道异常归 unavailable / 每次调用都问）
  - 估算：1.5 人日 ｜ 依赖：T1.16
- [x] **T2.7** 审批审计事件（`approval/asked` + `approval/decided`，同 id 配对）
  - 关键：**审计写失败即中止**
  - 产出：`mos4j-core` 的 `ApprovalAudit` + `mos4j-session` 的 `SessionApprovalAudit`（reason 只在 asked）
  - 证据：`SessionApprovalAuditTest`（5 条）+ `ExecPathSecurityTest.auditWriteFailureAbortsTheCall`
  - 估算：0.5 人日 ｜ 依赖：T2.6
- [x] **T2.8** 拒绝文案固定（含「不许绕」那句）
  - 产出：文案常量（实际类名 `net.hegq.mos4j.core.Texts`，统一出口）+ L3 场景断言
  - 关键：文案**照抄 Go**（§4.3）；语义等价的小差异允许，须 PR 说明
  - 验收：L3「审批人工拒绝」理由与文案表一致
  - 证据：`ExecPathSecurityTest.l3_5_*` + `SecurityFlowTest.humanRejectionReachesTheModelWithTheNoWorkaroundSentence`
  - 估算：0.5 人日 ｜ 依赖：T2.6, T0.7
- [x] **T2.9** 错误只可加重不可减轻（post-execute 可把成功改失败，不可把失败洗成成功）
  - 验收：L3「错误只可加重」场景通过
  - 产出：`PostHook`（接口层面只有加重能力）+ `ExecPath` finalize 单向判定
  - 证据：`ExecPathSecurityTest.l3_8_*`（2 条）
  - 估算：0.5 人日 ｜ 依赖：T1.16
- [x] **T2.10** 零开销降级测试（null 总线 ≡ 未注入；未装配扩展点时行为完全一致）
  - 证据：`ExecPathSecurityTest.nullBusesBehaveLikeNotInstalled` / `emptyBusesBehaveLikeNotInstalled` / `noSecurityMeansSameBehaviorAsBefore`
  - 估算：1 人日 ｜ 依赖：T2.1, T2.2
- [x] **T2.11** Go 不变式测试逐条译成 Java 测试（含 `TestGuardVerdictNotBypassableByHooks`）
  - 产出：`docs/contract/INVARIANT-TESTS.md`（逐条台账，Go 侧列已逐条抄录真实测试名）+ Java 测试
  - 验收：映射表里每条都有 Java 对应测试且绿 —— **J2 范围内全绿**；Go 侧原测试名已于 2026-11-06（Go 只读授权后）逐条抄录，共 137 个，**机器复核全部真实存在**（`grep -rn "^func Test" <Go 包>`）
  - 估算：1.5 人日 ｜ 依赖：T0.9
- [x] **T2.12** Go ↔ Java 首轮逐项对拍（2026-11-06 起）
  - 产出：`docs/contract/INVARIANT-TESTS.md` §3（对拍发现登记表，每条带 Go 文件行号证据）
  - 已核：七条不变式 + 十条机制的 Go 原测试名（137 个）；三协议流完整性/usage 口径；文件 jail 双校验；写前观察；截断/压缩；工具名清单
  - **已发现并已裁决（2026-11-06）**：① 工具名 `read_file`/`write_file`/`edit_file` vs Go `read`/`write`/`edit`；② 参数形状：`edit`（Go `edits[]`）、`grant_access`（Go `path`+`mode`）、`grep`（Go 多 `glob` 过滤）、`shell`（Go 多 `description`）
  - **裁决与落地**：**B13-1** 工具名改为 `read`/`write`/`edit`（Java 类名不变）；**B13-2** `grep.glob` / `glob.limit` / `ls.limit` / `shell.description` / `tool_search.limit`；**B13-3** `edit` 改 `edits[]`（数组/单对象/JSON 字符串、按原文定位、重叠报错、原子落盘）；**B13-4** `grant_access` 保留 Java 形状、**B13-5** 保留 deferred 两步 = 有意差异；**B14** skill 机制推迟到 J7；**B15** 误报已撤销
  - **机器门**：工具名与参数名清单由 `mos4j-tool` 的 `ToolContractTest` 守护（**B13 时 13 个**；J7 后升为 **14 个**，`skill` 条件注册 + 参数名 + 必填参数）
  - **额外发现（同一轮）**：① Go 侧模型可见工具 13 个 vs Java 13 个（Go 独有 `skill`，Java 独有 `activate`；三个文件工具名不一致）；② Go 的 `agent/skill` **技能机制** Java 完全没有（机制级缺口，不是命名差异）；③ `fieldnames.json` 与当前 Go 源码有 4 处漂移（3 个 skill 相关字段缺失 + `callId` 的 options 过期；**名称与 SHA 不受影响**）
  - **已更正的误报**：曾把 `http` 列为 Go 的模型可见工具——实为 `HTTPFetcher` 的实现标识（`web.Tools()` 只产出 `web_search` + `web_fetch`），无缺口
  - 估算：1 人日 ｜ 依赖：Go 仓库只读授权（已有）
- [x] **T2.13** Go 的「技能（skill）」机制：**已裁决**——本轮只登记，**推迟到 J7** 单独实现（新增模块与字段名清单变更须另行显式批准）；**J7 已落坐落地**（见 §12 T7.2–T7.11）
  - Go 侧证据：`agent/skill/{skill.go,tool.go,state.go,render.go}`；工具名 `skill`；事件 `skill/activate`（载荷 `skill{name,description,dir}`）；清单渲染 `<available_skills>` 带字节预算三级降级；`allowed-tools` 只解析不生效
  - Java 侧现状：`grep -rn "skill" mos4j-*/src/main` = **0 命中**；Java 的 `activate` 是 deferred 工具激活，语义不同
  - **为什么不能默认当「等价」**：一个是「技能正文进上下文 + 审计留痕」，一个是「把延迟加载的工具定义放进清单」
  - 补齐则需：新模块 `mos4j-skill`（目录发现 + `SKILL.md` frontmatter 解析 + 清单渲染 + `skill` 工具 + `skill/activate` 事件）+ 字段名清单增补（`skill`/`name`/`description`/`dir`）+ 事件类型新增
  - 估算：2 人日（补齐）/ 0.2 人日（登记差异）｜ 依赖：人工裁决

**G2 验收清单**：
- [x] L3 全绿（拒绝文案与 §4.3 一致）—— D1 段 L3-1 … L3-10 全绿；D2 / D3 段属 J3（已在 J3 点亮：D2 段 9/9、D3 段 2/2）
- [x] 「钩子无法绕过守卫」有结构性测试（不是约定，是类型层面的）—— `DualTrackStructureTest`
- [x] 载荷冻结违约被拒
- [x] 审批未装配 → 拒绝
- [~] Go 不变式测试逐条译过（映射表无空项）—— Java 侧无空项；Go 侧原测试名待授权后补齐（见 `INVARIANT-TESTS.md` §3）

---

## 5. J3 文件与沙箱（2–3 周）

- [x] **T3.1** `mos4j-fs` jail：**Lexical + Realpath 双校验**
  - 关键：**读也走 Realpath**（否则根内 symlink 指向 `/etc/passwd` 就能读出边界）
  - 估算：2 人日 ｜ 依赖：无
  - 证据：`mos4j-fs` 的 `SandboxedFs`（逐段解析）+ `SandboxedFsTest`（18 条）
- [x] **T3.2** 新建路径：向上找**最深存在祖先**再拼回后缀
  - 关键：`root/escape/new.txt`（叶子不存在但中间组件是越界链接）必须被拒
  - 估算：1 人日 ｜ 依赖：T3.1
  - 证据：`SandboxedFsTest.l3_13_leafMayNotExistButMiddleComponentStillChecked` / `newFileUnderNormalDirectoryIsAllowed`
- [x] **T3.3** symlink 逃逸三形态 + 深度上限 32（防环，提前拒不死循环）
  - 验收：目标是链接 / 中间组件是链接 / 链接环 → 三类各有测试
  - 估算：1 人日 ｜ 依赖：T3.1
  - 证据：`SandboxedFsTest.l3_12_symlinkTargetOutsideRootIsDenied` / `l3_13_symlinkAsMiddleComponentIsDenied` / `l3_14_symlinkLoopIsDeniedInsteadOfHanging`
- [x] **T3.4** `RootSet`（活根集合：并发安全 + 锚点稳定 + 加根对**下一次调用**立即生效 + 变更留痕）
  - 关键：加根是**追加**，锚点不变（锚点漂移比「新根只能用绝对路径」更危险）
  - 估算：1.5 人日 ｜ 依赖：T3.1
  - 证据：`RootSet`（读写锁 + 不可变快照 + 挂载首段消费）+ `RootSetTest`（8 条）
- [x] **T3.5** 结构化拒绝（`PathDeniedError` 带「该操作允许的根」）
  - 关键：**说「哪些根允许」比说「什么模式」有用**
  - 估算：0.5 人日 ｜ 依赖：T3.1
  - 证据：`PathDeniedError`（`requestedPath` / `allowedRoots` / `reason`）+ `SandboxedFsTest.denialCarriesTheAllowedRoots`
- [x] **T3.6** `mos4j-sandbox`：`Local` Runner（工作目录 + 超时缺省/上界 + 输出上限 + 环境裁剪）
  - 关键：工作目录**由宿主固定，不交给模型指定**；超时 = `min(请求 ?? 缺省, 上界)`
  - 估算：1.5 人日 ｜ 依赖：无
  - 证据：`LocalRunner` + `LocalRunnerTest`（14 条）
- [x] **T3.7** 资源限制（`ulimit -t/-v/-f`）+ 平台差异（macOS 跳过 `-v`）
  - 估算：1 人日 ｜ 依赖：T3.6
  - 证据：`ResourceLimits`（`applied()` / `skipped()` 显式报告生效与跳过项）
- [x] **T3.8** `ProcessGroupKiller` 接口 + `DescendantsKiller`（默认）+ **降级声明**
  - 关键：**非原子 = 尽力而为**，文档与 `Describe()` 必须写明；**不许假装等价**
  - 验收：起会 fork 孤儿的脚本 → 断言主进程被杀（**不断言孙子一定死**）
  - 估算：1 人日 ｜ 依赖：T3.6
  - 证据：`DescendantsKiller`（快照后逐个杀、先深后浅）+ `SandboxBoundaryTest.descendantsKillerDeclaresItsWeakness`
- [x] **T3.9** 路径强制隔离：`PathScope`（只收窄不放开）+ macOS Seatbelt 后端
  - 关键：写根含 `/` = 显式全开（逃生门）；不支持的平台**明确报错**，不退化成「没隔离的假装隔离」
  - 估算：1.5 人日 ｜ 依赖：T3.6, T3.4
  - 证据：`PathScope` / `PathScopes` / `SeatbeltScope` + `SandboxBoundaryTest`（13 条）
  - ⚠️ **强制效果未在本环境验证**：当前环境不允许应用 Seatbelt（`sandbox_apply: Operation not permitted`），运行时用例如实标为**跳过**
- [x] **T3.10** 写前观察门 + 版本令牌
  - 关键：令牌降级为 `dev:ino:size:mtimeNs`（用 `Files.getAttribute(path,"unix:dev"/"unix:ino")`，非 Unix 退化 `size:mtimeNs`）；**新建文件不需先读**（createIfAbsent）；**edit 一律要求先读**
  - 验收：三类场景各有测试（没见过就写 / 见过但已改 / 见过且未改）
  - 估算：1.5 人日 ｜ 依赖：T3.1
  - 证据：`ObserveGate`（结构化原因码）+ `VersionToken` + `ObserveGateTest`（11 条）
- [x] **T3.11** 文件工具 `read` / `write` / `edit`（原子写 + 观察门接线 + 行寻址 + 回执字段）
  - 关键：`edit` 唯一性命中（多处命中报错，不做 replace_all）；行尾归一 + BOM 保留；拒绝二进制
  - 估算：1.5 人日 ｜ 依赖：T3.10, T1.8
  - 证据：`ReadFileTool` / `WriteFileTool` / `EditFileTool` / `TextContent` + `FileToolsTest`（22 条）；`ShellTool` + `ShellToolTest`（6 条）

**G3 验收清单**：
- [x] 路径越界 / symlink 逃逸 / 丢失更新 三类事故各有测试
      → `SandboxedFsTest`（L3-11/12/13/14）+ `ObserveGateTest`（L3-15/16/17）+ `FileToolsTest`（读写越界与 symlink 中间组件）
- [x] 进程组降级写进文档 + `Describe()` 快照
      → `DescendantsKiller.description()` + `SandboxBoundary.caveats()` + `DescribeSandboxTest.describeReportsFileAndSandboxBoundaries`
- [x] 写前观察门三类场景绿
      → `ObserveGateTest`（没见过就写 / 见过但已改 / 见过且未改 / 已删 / 新建免读）

---

## 6. J4 上下文工程（2 周）

- [x] **T4.1** 截断（行/字节双限，默认 2000 行 / 50KB；按工具定向保留：`read` 留头、`shell` 留尾、其余两头各半；UTF-8 安全截断）
  - 估算：1.5 人日 ｜ 依赖：无
  - 落点：`mos4j-context` 的 `Truncation` / `TruncatedOutput`；守护 `TruncationTest`（9 条）+ `ToolOutputLimiterTest`（5 条）
  - 口径：**字节硬上限含截断标记本身**；不超限时逐字原样返回；保留行数只数内容行
  - 终检：支持更小的字节上限（`apply(toolName, content, byteLimit)`），给框架自己的注解留预算
- [x] **T4.2** 截断落盘逃生通道（宿主指定目录，必须在文件 jail 可读根内；落盘失败诚实降级）
  - 估算：0.5 人日 ｜ 依赖：T4.1, T3.1
  - 落点：`SpillStore` / `SpillResult` / `ToolOutputLimiter`；守护 `SpillStoreTest`（3 条）+ `ToolOutputLimiterTest`（5 条）+ `ContextFlowTest.spilledOutputPointsToTheFile`
  - 口径：越界**构造期**就 `PathDeniedError`；落盘原子写（同目录临时文件 + rename）；失败时内容原样返回并明说「未能保存」
  - 终检：模型看到的最终内容 = 截断内容 + 落盘提示，**提示也占字节预算**（两者加起来不超上限）
- [x] **T4.3** 压缩触发：两段式 token 估算（**基座是真实值**：最后一次模型调用的用量；其后新增事件按 chars/4）
  - 关键：`contextTokens > contextWindow - reserveTokens`；未配置 contextWindow 时**永不触发**（fail-closed）
  - 估算：1 人日 ｜ 依赖：T1.11
  - 落点：`Session.contextTokens()`（两段式）+ `CompactionPolicy`；守护 `CompactionBudgetTest`（7 条）
- [x] **T4.4** 压缩切割点（从尾部累计到 `keepRecentTokens`；取**超预算处之后最近的合法切割点**）
  - 关键：**切割点永不落在 tool 结果上**（保留段不能以孤儿回执开头）
  - 验收：构造 tool 结果位于切割点附近的用例 → 切割点自动前移/后移到合法位置
  - 估算：1.5 人日 ｜ 依赖：T4.3
  - 落点：`CutPointFinder`；守护 `CompactionCutPointTest`（3 条）
  - 口径：优先**回退到声明它的 assistant**（调用方与回执一起遮蔽）；找不到声明者则孤儿回执也遮蔽
- [x] **T4.5** 摘要生成（序列化格式 `[User]:/[Assistant]:/[Assistant tool calls]:/[Tool result]:` + `<conversation>` 包裹 + `<previous-summary>` 迭代 + 禁止续写对话 + 禁止调用工具）
  - 估算：1.5 人日 ｜ 依赖：T4.4
  - 落点：`Transcript` / `SummaryGenerator` / `ChatModelSummaryGenerator`；守护 `PreviousSummaryTest`（3 条）
- [x] **T4.6** 压缩事件落库 + 投影遮蔽（摘要进投影作 user 消息；被遮蔽事件**留在日志里不删**）
  - 关键：旧摘要在迭代压缩中被折叠进新摘要，不重复出现
  - 验收：L2 压缩场景通过
  - 估算：1 人日 ｜ 依赖：T4.5, T1.13
  - 落点：`CompactionService` / `CompactionResult` + 驱动接线（每轮决策前调 `maybeCompact`）；守护 `ContextFlowTest`（6 条接线：截断进回执 / 未装配原样 / 落盘给路径 / 压缩先行 / 压缩失败收尾 / Describe 声明装没装）
  - 口径：压缩事件归属**进行中的那一轮**（`CompactionService.compactionTurn()`），不挂到下一轮
- [x] **T4.7** 提示词分节装配（`Section` / `Builder`：Add 严格插入 / Set 覆写 / Complete 整段替换 / Clone 派生 + 中心顺序常量）
  - 关键：**装配期渲染一次**（保 prompt cache）；连续两轮 system 段逐字节一致
  - 估算：1.5 人日 ｜ 依赖：无
  - 落点：`PromptSection` / `PromptSections`；守护 `PromptSectionsTest`（9 条）
- [x] **T4.8** 上下文文件（候选名优先级 + **全局目录 → 由外向内 → 工作目录**的扫描顺序 + 同目录 override + 真实路径去重 + 字节预算裁剪 + 降级写进 warnings）——**2026-11-07 与 Go 逐条对齐**（发现规则与缺省值都改成 Go 同口径，详见 **T14.8**）
  - 关键：**框架不碰文件系统**（I/O 以 Reader 接口注入）
  - 终检：路径拼接也由 Reader 注入（`ContextFileReader.join`），虚拟文件系统宿主可覆写分隔符
  - 估算：1.5 人日 ｜ 依赖：T4.7
  - 落点：`ContextFileReader` / `ContextFiles` / `ContextFile`；守护 `ContextFilesTest`（9 条）
- [x] **T4.9** `TaskState` + `Auditor`（审计门白名单：只收环境自证的只读工具输出）
  - 估算：1 人日 ｜ 依赖：T1.11
  - 落点：`TaskState` / `Auditor`；守护 `AuditorTest`（5 条）
  - 口径：白名单是**封闭集合**（不允许通配符）；非白名单工具的输出不进状态并写明理由

**G4 验收清单**：
- [x] 压缩遮蔽行为正确（摘要在前、被遮蔽事件留日志、旧摘要折叠）—— `CompactionBudgetTest.maskingDoesNotRewriteTheLog` / `PreviousSummaryTest.previousSummaryIsFoldedNotAccumulated`
- [x] 切割点永不落在 tool 结果上（有测试）—— `CompactionCutPointTest.cutPointNeverLandsOnAToolResult` / `projectionStaysValidAfterCompaction`
- [x] 连续两轮 system 段逐字节一致 —— `PromptSectionsTest.renderIsStable`

---

## 7. J5 工具全集与联网（2 周）

- [x] **T5.1** `grep`（**RE2J**，非法正则直接报错不静默当字面量；`limit` 默认 100 / 硬上限 1000；二进制跳过；单文件 1MB / 单次 2 万文件上限）
  - 落点：`mos4j-tool/builtin/GrepTool`；守护 `BuiltinSearchToolsTest`（grep 5 条）
- [x] **T5.2** `glob`（`*` / `**` / `?` / `[...]` / `{a,b}`；不含 `/` 按文件名匹配、含 `/` 按相对根路径匹配）
  - 落点：`GlobPattern`（模式 → RE2J 正则，括号不配对报错）+ `GlobTool`；守护 `BuiltinSearchToolsTest`（glob 5 条）
- [x] **T5.3** `ls`（含隐藏项、按名排序、每项 `{name,type,size}`）
  - 落点：`LsTool`（不递归，上限 5000）；守护 `BuiltinSearchToolsTest`（ls 2 条）
- [x] **T5.4** `current_time`（无安全副作用）
  - 落点：`CurrentTimeTool`（时钟注入可测）；守护 `BuiltinSearchToolsTest.currentTimeUsesInjectedClock`
- [x] **T5.5** `grant_access`（加根走审批；**不自己判「能不能加」**；模型只有「申请」的能力）
  - 落点：`GrantAccessTool`（`AccessApprover` 宿主回调）；守护 `GrantAccessToolTest`（6 条：批准加根 / 拒绝不加根含「不许绕」/ 回调异常 fail-closed / 挂载名单段 / 目录缺失 / 批准不缓存）
- [x] **T5.6** `tool_search`（BM25 k1=1.2 b=0.75 + camelCase 分词 + 停用词 + 简单词干 + **CJK bigram 扩展**）
  - 落点：`searchtools/Bm25Index` + `ToolSearchTool`；守护 `DeferredToolsTest`（BM25 3 条）
- [x] **T5.7** Registry deferred 支持（`registerDeferred` / `deferredTools` / `activate`）+ 驱动「历史工具名并入」兑底
  - 关键：deferred 集非空才自动注册 `tool_search`；激活态**下一轮生效**
  - 落点：`ToolRegistry.registerDeferred` / `DeferredToolCatalog` / `ActivateTool` + `ReActDriver`（每轮决策前重组装清单 + `admitHistoricalTools`）+ `Agent.describe()` 声明；守护 `DeferredToolsTest`（5 条注册表/目录）+ `DeferredFlowTest`（2 条接线）
- [x] **T5.8** `web_search`（provider 接口 + 归一化词汇表 + 不可信内容标注 + 非 2xx 是结果不是错误）
  - 落点：`web/SearchProvider` / `WebSearchTool`（`UNTRUSTED_NOTE` 冻结文案）；守护 `WebToolsTest`（3 条）
- [x] **T5.9** `web_fetch`（SSRF 四条硬防线：公网地址校验 / **地址钉住**防 DNS rebinding / 只跟同源重定向 / 体积与超时上限 + 只解 UTF-8 + 非文本类型响亮失败）
  - 落点：`web/PublicAddresses` / `PinnedConnector` / `WebFetchTool`；守护 `WebToolsTest`（7 条：回环 / 内网字面量 / IPv4 映射伪装 / 链路本地 / 协议与主机 / 公网判定边界）
- [x] **T5.10** 工具规范（`Guideline` 接口 + 跨调用指引进系统提示词）
  - 关键：单次调用怎么传参归 Description，跨调用约定归 Guideline
  - 落点：`tool/Guideline` / `Guidelines`（聚合渲染逐字节稳定）；守护 `WebToolsTest.guidelinesRenderStably`

**G5 验收清单**：
- [x] 十个内置工具行为与 MoS 语义一致（按 Java 侧冻结口径自建；工具名 `grep/glob/ls/current_time/grant_access/tool_search/activate/web_search/web_fetch` + J3 的 4 个文件/命令工具；**2026-11-06 已逐字核对 Go 侧 builtin**：十个非文件工具名逐字一致，文件工具三名 + 四处参数形状不一致 → **已裁决并落地 B13-1/2/3**，详见 `INVARIANT-TESTS.md` §3）
  → `BuiltinSearchToolsTest`（17 条）+ `GrantAccessToolTest`（6 条）+ `DeferredToolsTest`（9 条）+ `DeferredFlowTest`（2 条）+ `WebToolsTest`（10 条）+ `ToolContractTest`（4 条：工具名与参数名清单守护）
- [x] grep 用 RE2J（**代码里不得出现 `java.util.regex`**）
  → `mos4j-tool/pom.xml` 直接依赖 `com.google.re2j`；全仓源码扫描 `import java.util.regex` = 无（CI C6 门）
- [x] SSRF 五条防线各有绕过测试（2026-11-09 第五轮补全为五条，见 T17）
  → 防线一（URL 校验）与防线二（公网校验）判定层用例：`PinnedConnectorTest`（8 条：URL 校验 / 公网地址分类 / 内容类型归类 / 同源 / 上限归一化 / UA）+ `WebToolsTest`（四类私网拒绝 + URL 拒绝成工具错误）；防线三（裸 Socket 地址钉住）与防线四（同源重定向）、防线五（体积与时间上限）在 `PinnedConnectorTransportTest` **22 条真 socket** 用例里逐条对拍（chunked / gzip / 双上限 / 同源与跨源重定向 / 跳数上限 / 注入解析器仍过公网校验）；真机 rebinding 对拍不可行——边界已登记（`L3-SCENARIOS.md` D4 说明 + `SELF-INVENTED.md` SI-22）

---

## 8. J6 三协议 + 硬化（2–3 周）

- [x] **T6.1** Anthropic 适配（请求/响应 + 流式 + **usage 分两处到达逐字段合并，delta 赢**）
  - 落地：`mos4j-llm/protocol/anthropic/{AnthropicConfig,AnthropicDtos,AnthropicStreamDtos,AnthropicChatModel}.java`；`L1AnthropicScenariosTest` 12 条全绿（A1–A10 语料 + 非流式 + 请求形状）
  - 估算：2.5 人日 ｜ 依赖：T1.5
- [x] **T6.2** Anthropic 流完整性（`message_stop` 结束标记；只发 stop 不发 delta → **判完整**）
  - 落地：A5（只有 message_stop → 完整、finishReason 空合法）/ A4/A6（无结束信号 → `StreamTruncatedException`）全绿
  - 估算：0.5 人日 ｜ 依赖：T6.1
- [x] **T6.3** Gemini 适配（`finishReason` 判定 + `require_finish` 开关）
  - 落地：`mos4j-llm/protocol/gemini/{GeminiConfig,GeminiDtos,GeminiChatModel}.java`；`L1GeminiScenariosTest` 6 条全绿（G1/G2/G5a/G5b + 非流式 + 请求形状）；Gemini 无终止哨兵，读到 EOF 为止，usageMetadata 在 finishReason 之后到达不丢
  - 估算：1.5 人日 ｜ 依赖：T1.5
- [x] **T6.4** 取消/超时贯通（`CancellationToken` 接入全部可阻塞点 + **可阻塞点清单**逐项核对 + 审批阻塞用虚拟线程 + 取消不留空洞）
  - 落地：①HTTP（`HttpTransport` 已有真取消，future.cancel 中止交换）；②ExecPath 新增 `executeBatch(...,token)` 重载：取消后未开始的调用回填「已取消，未执行」，回填序与配对保持（无空洞），null 令牌零开销；③重试退避等待分片检查取消（T6.5 协同）。可阻塞点清单与测试见 `J6-STATUS.md`。审批阻塞迁虚拟线程未单独立项（审批在 preflight 串行段，宿主回调线程属宿主域）——诚实边界记录于 `J6-STATUS.md`
  - 估算：2 人日 ｜ 依赖：T1.16, T2.6
- [x] **T6.5** 重试（默认不装配就没有重试；只重试瞬时错误；**取消是终止性的**；退避有界指数 + 抖动；流式只在未吐出内容时重试）
  - 落地：`llm/{RetryPolicy,RetryPolicies,RetryingChatModel,RetryExecutors}.java`；`RetryingChatModelTest` 9 条；装饰器模式，默认不装配即透传
  - 估算：1.5 人日 ｜ 依赖：T1.7
- [x] **T6.6** 并发硬化（虚拟线程 + `Semaphore` + 屏障分组 + 独占调用自成屏障 + 并发判定 fail-closed 含 panic 归独占）
  - 落地：结构 J1/J2 已成立；补硬化测试 5 条（Semaphore 上限、屏障隔离、panic 不炸整批、虚拟线程验证、分类器异常归独占）
  - 估算：1.5 人日 ｜ 依赖：T1.16
- [x] **T6.7** 硬化 fuzz（参数容错解析 / SSE 解析 / JSONL 尾行 / 投影自愈）
  - 落地：`ToolArgsFuzzTest`（500 轮随机输入）/ `SseParserFuzzTest`（400 轮）/ `JsonlTruncationFuzzTest`（200 轮字节级截断）。**抓到并修复 3 个真实缺陷**：①`JsonlPersistence.load` 严格 UTF-8 解码对多字节字符中间截断抛异常（违反「尾部半行可丢」）；②`ToolArgs.normalize` 只接 IOException，Jackson 包装的 RuntimeException 泄漏；③OpenAI 响应/流式 DTO 不忽略未知字段（服务商加字段即炸，G6 之外的真实健壮性缺陷）
  - 估算：1 人日 ｜ 依赖：无
- [x] **T6.8** 性能（注册表循环内零反射 + 工具清单顺序稳定 + 基准）
  - 落地：注册期缓存 schema 已成立（`ToolRegistry` 注册即 `resolveSchema` 缓存）；`registryListIsZeroReflectionAndStableOrder` 验证清单顺序 = 注册顺序、跨调用稳定、schema 来自缓存
  - 估算：0.5 人日 ｜ 依赖：T1.8
- [x] **T6.9** CLI `mos4j` 最小形态（装配 + 跑一轮）
  - 落地：`mos4j-sdk/net/hegq/mos4j/cli/Main.java`（`--protocol/--api-key/--base-url/--model/--workspace/--log-dir/--session/--no-file-tools/--help`；单轮执行，诚实边界：多轮 REPL/审批交互未做）；`MainTest` 5 条（真实 HTTP 跑一轮 + 落盘校验 + 用法/退出码）
  - 估算：0.5 人日 ｜ 依赖：T1.17
- [x] **T6.10** `mos4j-sdk` 门面：宿主装配 DSL（Builder）+ 默认装配（2026-11-05 补登记：J1 只建了空模块骨架，模块骨架来自骨架阶段）
  - 落地：`net.hegq.mos4j.sdk.Mos4j.builder()...build()`；协议缺省 OpenAI（环境变量 `OPENAI_API_KEY` 等，缺密钥 fail-fast 报变量名）；缺省装配文件四件套（jail 锚工作目录）；`session(id)` 打开/恢复；`Mos4jTest` 5 条；门面零新依赖（依赖审计 sdk 模块亦通过）
  - 验收：一次依赖即可拿到可跑的 Agent；门面不引入任何 SDK 之外的依赖
  - 估算：1 人日 ｜ 依赖：T1.17

**G6 验收清单**：
- [x] L1 全场景通过（三协议）——Anthropic 12 + OpenAI 5 + Gemini 6 全绿，`@Disabled` 归零（原 14 条跳过点亮）
- [x] 取消/超时无泄漏（线程、进程、文件句柄）——HTTP 真取消（future.cancel）、ExecPath 取消不留空洞、重试退避中取消立即终止；fuzz/取消测试全绿（证据见 `J6-STATUS.md`）
- [x] 依赖审计仍只有 3 个运行时依赖——11 模块 + sdk 全部 `No dependency problems found`；`import java.util.regex` = 0、Spring = 0

---

## 9. 任务汇总与估算口径

| 里程碑 | 任务数 | 净开发人日 | 折算日历（1 人，×1.0） |
|---|---|---|---|
| J0 | 10 | 8.0 | 1.6 周 |
| J1 | 18 | 18.0 | 3.6 周 |
| J2 | 11 | 12.0 | 2.4 周 |
| J3 | 11 | 14.0 | 2.8 周 |
| J4 | 9 | 11.0 | 2.2 周 |
| J5 | 10 | 11.0 | 2.2 周 |
| J6 | 10 | 12.5 | 2.5 周 |
| **合计** | **79** | **86.5** | **~17 周（1 人）** |

> 数字由任务条目的「估算」字段机械累加得出（可对 `docs/mos4j-tasks.md` 的估算行直接求和核对）。

**与上一版（对拍口径）的差异**：定位从「逐字节对拍的移植」放宽为「参考实现」（整体方案 §0.0），卸掉了 Go 导出器与跨语言对拍，J0 从 10.5 人日降到 8.0 人日；starter 移出 J6 进按需清单（T6.9 保留为 CLI）。**2026-11-05 补登记 T6.10（SDK 门面）**，合计 **86.5 人日 ≈ 17 周（1 人）**，仍高于原方案的 14–16 周——差额来自原方案未计入的工程基建与对齐细节（见下）。

| 差额项 | 人日 | 能否裁 |
|---|---|---|
| 工程基建（CI / 边界检查 / PR 模板 / 贡献指南 / Javadoc 门） | ~3 | **不可裁**——裁掉就是防线没了 |
| JSON `omitempty` 对齐 + 手写 Serializer（Go 侧是自定义 MarshalJSON） | ~2 | 不可裁（JSONL 日志形态正确的前提） |
| J5 联网工具（web_search/web_fetch SSRF） | ~3.5 | **可裁**（推迟，工具面先不含联网） |
| J6 Gemini 适配 | ~1.5 | 可裁（先两协议） |
| J6 CLI + fuzz + 性能 | ~2 | 可裁（推迟） |

**裁剪后的最短路径**：86.5 − 3.5（联网）− 1.5（Gemini）− 2（CLI/fuzz/性能）− 1（SDK 门面）= **约 78.5 人日 ≈ 15.7 周（1 人）**。

**并行**（若有 2 人）：约 10–12 周。铁律：J1 之前不能有第二个人同时改协议层；`mos4j-execpath` 与 `mos4j-session` 的事件契约任何时候只能一人改。

---

## 10. 按需清单（不在本次承诺内）

| 项 | 触发条件 | 估算 | 状态 |
|---|---|---|---|
| ~~**Spring Boot starter**（自动装配：`ChatModel` / `Registry` / `Persistence` / 审批通道；配置属性化；条件装配；无自动装配时**不静默降级**；starter 能自动装配跑通一个 turn）~~ | 首个真实 Spring 宿主需求出现 | ~1.5 人日 | ✅ **已交付（2026-11-06）**——见下方 T-SB.1…T-SB.6 |
| 与 Go 版的跨语言对拍（导出器 + 三层 golden） | 需要与 Go 版互操作（消费 Go 版会话日志 / 跨语言验收） | ~4 人日 + 长期维护 | 未做 |
| M3+ 功能（多智能体 / **MCP** / ~~Skills~~ / 插件化） | 单独立项 | — | **Skills ✅ 已交付（J7）**；**MCP ✅ 已交付 M0–M3**（见下方 T-MCP.0…T-MCP.3）；多智能体 / 插件化未做 |

### 10.2 MCP 接入任务分解（按需模块 `mos4j-mcp`，`-Pmcp` 构建）

> **2026-11-08 现状**：本节已**全部交付**，且 MCP 已从 `mos4j-mcp` **并入 `mos4j-tool`**（进默认 reactor，官方 SDK 为 optional 依赖，根 `-Pmcp` profile 取消）。本节保留当时的分解与交付记录。

> 口径与进度见 [`docs/contract/MCP-STATUS.md`](contract/MCP-STATUS.md)。

- [x] **T-MCP.0 立项 + 底座**（2026-11-07）：新增第 13 个模块 `mos4j-mcp`（**不进默认 reactor**，父 POM 的 `mcp` profile，`./mvnw -Pmcp verify`）；官方 MCP Java SDK **2.1.0**（**不手写 JSON-RPC**：2026-07-28 规范废弃了 initialize/roots/sampling）；契约层（`McpTransport` / `McpExposure` / `McpServerConfig` / `McpToolInfo` / `McpContent` / `McpCallResult` / `McpError` / `McpClient`）+ 命名（`mcp__<server>__<tool>`，超 64 字节截断 + SHA-256 后缀）+ 适配（schema 原样透传、上游 `isError` → 工具失败）+ **真 stdio 子进程 E2E**（`SdkMcpClientE2ETest` 4 条）。**依赖纪律破例**：slf4j-api / reactor-core / json-schema-validator 只进本模块（enforcer 用 `combine.self="override"` 改窄禁令，其余照旧）。**23 条测试全绿**；13 模块依赖审计全绿。
- [x] **T-MCP.1 多服务器管理器**：并发连接（虚拟线程）、**两阶段换代**（先并发取全量，再整体写进注册表；任一环节失败不写半套）、失败隔离（一台连不上不影响其他）、**scope 隔离**（`mcp:<server>`）、快照诊断（`McpSnapshot`：每台状态 + 各档工具数 + 失败原因）、单台重连（`reload`）、失败保留上一代。**前置已补**：`ToolRegistry.replace(scope, tools, deferred)`（先校验整批再落盘）。
- [x] **T-MCP.2 曝光三档落注册表 + instructions 注入**：`direct` 直接进清单；`deferred` 进目录（搜到后激活）；`hidden` 进注册表但被可见性层挡住——模型看不见、也搜不到，宿主仍可程序化调用（**前置已补**：`ToolRegistry.setVisibilitySlot` 具名可见性槽，同名整层替换、多槽 AND 叠加）。instructions **每会话注入一次**（`Session.claim`）、按 32KB 预算**整段省略**、走 user 侧（写一条 user 事件，不进静态系统提示词，保 prompt cache）。**门面**：`McpKit.attach(registry, configs)` 一把接上（刻意不放进 SDK 门面：否则官方 SDK 的传递依赖会进十二模块基线）。
- [x] **T-MCP.3 认证 + 资源工具 + policy 联动 + 门面装配**（2026-11-07 落地）：
  - **认证**：`McpTokenProvider`（每次请求取一次、**不缓存**；空串不注入；抛错归认证类）+ `McpError.Kind.AUTH`（401/403 独立分类）。守护：`McpAuthTest`（5 条，JDK `HttpServer` 真发 HTTP）。
  - **资源工具三个**：`mcp_resource_list` / `mcp_resource_templates` / `mcp_resource_read`（工具面恒为 3；显式 `server` 参数路由；任一可见服务器有资源才注册；hidden 服务器的资源不可达；二进制只给长度与类型）。守护：`McpResourceToolsTest`（8 条）。
  - **policy / guard 联动**：被拒的 MCP 工具不进模型清单、点名调用被守卫拦下（可见性槽与运行时守卫读同一份名单）。守护：`McpPolicyIntegrationTest`（3 条）。
  - **门面装配**：`PromptSections` 新增 `mcp_servers` 分节（中心顺序：技能清单 → MCP 服务器摘要 → 工具指引）；`DescribeContributor` 让按需模块往默认模块的槽写装配事实（`McpKit.describeContributor()`）；`Config.closer(...)` + `Agent.close()`（幂等、逐个关、关不掉不拖垮其余）。守护：`PromptSectionsTest`、`McpKitWiringTest`（4 条）、`AgentCloseTest`（4 条）。
  - **Starter 接入有意不做**：Starter 引官方 SDK = 把 SLF4J / Reactor / json-schema-validator 带进 Starter 基线；MCP 仍是按需模块，宿主自己在 Starter 之外接。
  - **冻结清单口径**：MCP 工具与 MCP 资源工具都**不进**内置 14 工具清单，由 `mcpToolsAreNotInTheFrozenList` / `mcpResourceToolsAreNotInTheFrozenList` 两条守护测试守住。

### 10.1 Spring Boot starter 任务分解（全部已交付）

- [x] **T-SB.1 模块骨架**：新增 `mos4j-spring-boot-starter`，**不进默认 reactor**（父 POM 的 `starter` profile，`./mvnw -Pstarter verify` 才构建）；父 POM 集中 `spring-boot.version`（3.5.16）+ 导入 Spring Boot BOM。
- [x] **T-SB.2 属性化装配**：`Mos4jProperties`（前缀 `mos4j`，20 个属性，配置元数据由 `spring-boot-configuration-processor` 生成）；`Mos4jAutoConfiguration` 产出 `Mos4j` / `Agent` / `JsonlPersistence` / `Mos4jRunner` 四个 Bean，均带 `@ConditionalOnMissingBean`（宿主可整体覆盖）。
- [x] **T-SB.3 条件装配 + 不静默降级**：`mos4j.enabled` 缺省 true；启用但缺密钥 → **启动失败**并指名环境变量；`mos4j.approvals.required=true` 但无 `ApprovalChannel` Bean → **启动失败**；显式 `enabled=false` → 一个 Bean 都不给（状态可见）。
- [x] **T-SB.4 宿主能力接线**：容器里的 `ChatModel` / `ToolRegistry` / `ApprovalChannel` / `GuardBus` / `HookBus` / `PostHook` 直接接进装配；输出限流缺省装、压缩按 `context-window` 装（未配置不装）。
- [x] **T-SB.5 端到端验收**：`Mos4jStarterTurnTest` 真跑一轮（真实 HTTP 回放 OpenAI 响应 → 拿到答案 → 会话落盘 + Header + assistant 事件）；`Mos4jAutoConfigurationTest` 13 条覆盖上述口径（缺省装配、显式关闭、缺密钥 fail-fast、环境变量兜底、宿主自带模型不要密钥、审批必装/接上、限流缺省装、压缩按窗口装/不装、落盘目录在 jail 内可用 / 越界失败 / 无可读工具失败）。
- [x] **T-SB.6 依赖纪律**：Spring 只出现在 starter（SDK 12 模块运行时依赖仍只有 Jackson / RE2J / JDK）；父 POM 的 enforcer 门在 starter 里**改窄**（只放行 Spring，Guava / ORM / Lombok / SLF4J / Logback 照旧禁；已做负向验证——临时加 `org.slf4j:slf4j-api` 即构建变红，已回滚）；CI 的 C6 扫描从 `mos4j-*/src/main` 通配改为**显式 12 模块列表**（通配会把 starter 合法的 Spring import 判成违规——已实测：旧口径命中 8 处、新口径 0 处）；CI 新增独立 `starter` job（`-Pstarter verify`）。
- [x] **顺带修的门面缺陷**：`Mos4j` 门面此前装配了文件工具却**没把 jail 边界写进 `Config`**，导致 `Agent.describe()` 谎报「未装配文件 jail」（工具明明被 jail 着）——已修（`Mos4jTest.describeReportsTheJailThatIsActuallyInstalled`）；门面另新增可选能力装配（`guards` / `hooks` / `approvals` / `postHook` / `outputLimiter` / `compaction` / `tools` / 边界快照）与公开的 `Mos4j.defaultModel(...)`（starter 与门面共用一份「协议 → 环境变量 → 默认地址」真相，不写第二遍）。


---

## 11. 追溯矩阵（不变式 → 守护任务 → 场景测试）

| 不变式 / 机制 | 守护任务 | 场景测试 |
|---|---|---|
| fail-closed | T1.16, T2.6, T3.8, T5.5 | L3-未知工具 / L3-参数非法 / L3-无审批通道 |
| 日志即事实 | T1.11, T1.12 | L2-孤儿 turn |
| 审计不变式 | T4.9 | （白名单单测） |
| 上下文是稀缺资源 | T4.3–T4.6 | L2-含压缩事件 / L2-迭代压缩 |
| Hook/Guard 双轨制 | T2.1–T2.3, T2.11 | L3-载荷冻结违约 |
| 零开销降级 | T2.10 | （等价性单测） |
| 依赖纪律 | T-INF.2, T-INF.3 | — |
| 载荷冻结 | T2.3 | L3-载荷冻结违约 |
| 回填序 = 调用序 | T1.16 | L3-并发组反序完成 |
| 错误只可加重 | T2.9 | L3-错误只可加重 |
| 投影自愈 | T1.13 | L2-孤儿 tool/call |
| 流完整性按结束标记 | T1.5, T6.1, T6.2, T6.3 | L1-只发 message_stop / L1-真截断 / L1-只发 [DONE] |
| 用量口径统一 | T1.6 | L1-usage 分项和=总计 / L1-delta 赢过 start |
| 写前观察 | T3.10 | （三类场景单测） |
| 路径双校验 | T3.1–T3.3 | （三形态单测） |
| 非零退出码不是错误 | T3.6, T5.10 | （shell 单测） |
| 拒绝文案带「不许绕」 | T2.8 | L3-审批人工拒绝 |

---

## 12. J7 技能机制（Go `agent/skill` 的 Java 语义重写）

> 已获用户批准（设计 / 契约变更 1–5 / Starter 第 6 项 / 审计落点方案 A）。
> **不新增模块**：能力落在既有 `mos4j-tool` / `mos4j-core` / `mos4j-session` / `mos4j-driver` / `mos4j-sdk`，保持 12 模块边界。

- [x] **T7.1 B16：Jackson 3 升级批次**（J7 的前置）
  - 坐标：`tools.jackson.core:jackson-databind/core:3.2.4` + `tools.jackson.dataformat:jackson-dataformat-yaml:3.2.4`；注解仍是 `com.fasterxml.jackson.core:jackson-annotations:2.22`（注解不随 databind 大版本走）
  - API 迁移：`ObjectMapper.configure` → `JsonMapper.builder()`；`JsonSerializer` → `ValueSerializer`；`SerializerProvider` → `SerializationContext`；`JsonProcessingException` → `JacksonException`（**继承 RuntimeException**，不再受检）；`fields()/fieldNames()` → `properties()/propertyNames()`；`writeXxxField` → `writeXxxProperty`
  - **行为差异 1 处（已修）**：Jackson 3 默认打开 `FAIL_ON_TRAILING_TOKENS` → 参数 JSON 后面还有内容现在**报错**（Jackson 2 会只读第一个值、把尾巴静默丢掉）。这与 Go 的 `json.Unmarshal` 一致，也与机制 M9「不是合法 JSON 就显式报错」一致 → 修正 `FileToolsTest.editReplaceAllIsNotOffered`（原本靠畸形 JSON 夹带额外字段），并新增 `BuiltinSearchToolsTest.trailingContentAfterTheObjectIsRejected` 钉住新口径
  - I7 条文同步修订为「Jackson 家族 / RE2J / SnakeYAML 系 / JDK」（**机械门不动**：Enforcer 的 `bannedDependencies` 列表不变）
  - 验证：默认 reactor 13 项 SUCCESS（450 通过 / 1 跳过）；`-Pstarter` 14 项 SUCCESS（464 通过 / 1 跳过）；12 模块 + starter `dependency:analyze` 全 `No dependency problems found`；C6 源码扫描 12 模块 Spring=0 / `java.util.regex`=0
- [x] **T7.2 技能目录发现 + frontmatter 解析**（`mos4j-tool` 的 `net.hegq.mos4j.tool.skill`）
  - 关键：`SKILL.md` + YAML frontmatter（`name` / `description` 必需）；`name` kebab-case ≤ 64；`description` ≤ 1024；**坏技能跳过并诊断，不静默截断**；同名技能先发现先得并产生诊断
  - YAML 用成熟方案（Jackson 的 `jackson-dataformat-yaml` → `snakeyaml-engine`），不手写 YAML 子集；裸 `~` 要对齐 Go `yaml.v3`（Go 是 null，Jackson 3 是字符串）
  - **落地**：`SkillMetadata` / `Skill` / `SkillReader` / `OsSkillReader` / `SkillFrontmatter` / `SkillCatalog`（`SkillCatalogTest` 33 条：发现序、裸 `.md` 不算、同名先到先得、三类坏技能各一条诊断、目录不存在只诊断、`name` 缺失回退目录名、BOM、重复键、裸 `~`、`disable-model-invocation`、`allowed-tools` 不生效诊断）
- [x] **T7.3 清单渲染 + 字节预算降级**（`<available_skills>`）
  - 关键：完整清单 → 仅名称 → 部分条目并说明省略数 → 最小提示 → 不注入；默认预算 8 KiB
  - **落地**：`SkillCatalog.render()` 五级（全量带描述 → 只列名 → 逐条塞到位 → 最小形态 → 空串）；渲染纯函数逐字节稳定（两次一致有测试）
- [x] **T7.4 `skill` 工具 + 审计**（模型可见工具面 13 → 14）
  - 关键：参数只有 `name`；**正文调用时现读**（不驻留快照）；仅用户可调用的技能（`disable-model-invocation: true`）模型不得加载；**激活审计先于状态变更**（审计写失败 → 本次调用失败、正文不外泄）
  - 审计落点 = 方案 A：工具侧 `AtomicReference<SkillAudit>` 槽，driver 每轮装入当前会话审计器；**不改 `ExecPath.Security`**
  - **落地**：`SkillTool` + `SkillState` + `SkillAudit`（core）+ `SessionSkillAudit`（session）；`SkillToolTest` 15 条（正文与目录、未知技能提示目录可能已更新、仅用户可调用 fail-closed、审计失败不返回正文、mismatch 只诊断、mismatch 写失败不拦加载、无审计器也能用、每轮换状态、重复激活幂等、正文损坏报错、工具元数据、返回键序）
- [x] **T7.5 技能目录重扫**（`Agent.reloadSkills()`）
  - 关键：显式、幂等、**全量**重扫；新快照**原子整体替换**（不出现半个目录的新旧混合）；digest 只含元数据不含正文；差异明细 `Added/Removed/Updated/Notice`
  - **落地**：`SkillCatalog.reload()` + `SkillReloadResult`；`SkillCatalogTest` 与 `SkillFlowTest.reloadPicksUpNewSkills`（新增技能进清单、静态提示词不重渲染）
- [x] **T7.6 用户显式调用**（`/name`）
  - 关键：只有首个 token 形如 `/name` 且命中已知技能才展开；尾部参数追加在正文后
  - **落地**：`SkillCatalog.expandInvocation()` + `Agent.expandSkill()`（句中出现 `/deploy` 不展开、`null` 入参不炸）
- [x] **T7.7 事件与字段名清单**
  - 事件新增 `skill/activate`（载荷 `skill{name,description,dir}`）与 `skill/allowed-tools-mismatch`；**skill 事件不进消息投影**（与 `approval/*` 同口径）
  - `mos4j-core` 新增一个公开接口 `SkillAudit`（`activate(...)` + `allowedToolsMismatch(...)`）
  - 字段冻结清单升为 **80 条 / 71 名 / SHA-256 `3d35911d810641c25b8ac0da032ac6f8c1d80dd90c240a4aafe5e95d4714912c`**（只并入 `skill`/`name`/`description`/`dir`/`missingAllowed` 五个必要差异）
  - **落地**：`EventKind` +2 / `SkillEvent` / `Event.skill` / `EventJson.writeSkill` / `SessionSkillAudit`；`SessionSkillAuditTest` 5 条 + `EventJsonTest` 2 条（`missingAllowed` 空省略、`name` 无条件）
- [x] **T7.8 提示词接线**：`PromptSections.CANONICAL_ORDER` 插入 `skills`（`base/environment/context/skills/instructions/tools`）；技能清单位置 = 项目上下文之后、工具指引之前
  - **落地**：另加 `PromptSections.insert(rendered, name, content)`（宿主把 prompt 当整串交过来时不经过 `Builder`，位置仍必须落在中心顺序位置，否则 prompt cache 失效）；`PromptSectionsTest` 现 16 条（含新增的位置/纯函数/空内容/空段名用例）
- [x] **T7.9 SDK / Starter 接线**：`Mos4j.Builder.skills(dirs)`；Starter 配置元数据 20 → 23
  - **落地**：`Mos4j.Builder.skills(Path...)` + `skillLimits(int,int)`；Starter `mos4j.skills.dirs/max-body-bytes/max-catalog-bytes`（相对路径按 `mos4j.workspace` 解析，不以进程 CWD 为锚）；元数据实测 23 条；`Mos4jTest` +3 条、`Mos4jAutoConfigurationTest` +3 条
- [x] **T7.10 `allowed-tools` 只诊断不生效**：装配期提示「当前不生效」；激活时与可见工具集求交并留痕 `missingAllowed`；**不改变执行工具面**（不造第二套安全真相）
  - **落地**：`SkillFrontmatter` 解析 + 装配期 warning；`SkillTool` 激活时求交（`ToolRegistry.visibleNames()` 探针，每轮现查）→ `allowedToolsMismatch`（吞异常）
- [x] **T7.11 测试**：目录发现 / 同名先到先得 / 坏技能降级 / 正文调用时现读 / 清单多级降级 / 重扫幂等与差异明细 / 原子替换 / `/name` 展开 / 仅用户可调用 / 审计失败即失败 / mismatch 只诊断不拦加载 / 条件注册 / 提示词位置 / YAML 标量口径 / E2E
  - **落地**：2026-11-07 全量验证 —— 默认 reactor **525 通过 / 1 跳过**（13 项 SUCCESS）；`-Pstarter` **542 通过 / 1 跳过**（14 项 SUCCESS）；12 模块 + starter 依赖审计全 `No dependency problems found`；C6 扫描 `import org.springframework`=0、`import java.util.regex`=0（含 `src/test`）、裸 NUL 字节 0（日志 `.j7log2/`）

**明确不做**：技能级工具收窄（`allowed-tools` 不生效）；技能正文进上下文摘要；运行期组件/插件热加载（技能目录是**数据面刷新**，不是组件替换）。

---

## 13. J8 路径强制（Go `sandbox/` 的 Linux/Windows 后端对齐）—— 口径：**先过 Mac 的**

- 口径：用户先裁决 **「与 MoS」**（缺省装配 + fail-closed），后收窄为 **「先过 Mac 的，Linux 和 Windows 暂时不验证」**
  → macOS = 唯一**已验证 + 缺省装配**的平台；Linux = 代码在位但**默认不装配**；Windows = 未实现
- [x] **T8.1 Seatbelt 对齐**：profile 与 Go 的 `seatbeltProfile` **逐条对齐且同形态（一行）**：`deny file-write*` + `(literal "/dev/null")` + 每写根 `(subpath …)`；写根 `toRealPath` 规范化（软链根不再拦自己的写）；SBPL 转义；`narrowTo` 补绝对路径校验（对齐 `validateScope`）；`sandbox-exec` 缺失在 `wrap` 阶段就报错
- [x] **T8.2 `PathScopes` 语义修正**：`supported()` = 「**有已验证的后端**」（当前 = macOS Seatbelt）；新增 `status()`（平台后端状态，进 Describe caveat）；新增 `derive(workDir)`（对齐 Go `deriveScope`）；无后端平台抛 `UnsupportedOperationException` 并点明缺什么
- [x] **T8.3 fail-closed 管道**：`LocalRunner` 把 `wrap` 抛错转成 `RunResult.notStarted("路径强制不可用: …")`——命令一个字节都不跑
- [x] **T8.4 SDK 缺省装配**：`Mos4j.fileTools()` 在 `PathScopes.supported()` 为真时 `pathScope(PathScopes.derive(anchor))`（写根 = 工作区）
- [x] **T8.5 macOS profile 语法真机验证**：`sandbox-exec -p '<profile>' /usr/bin/true` —— 正确 profile **exit 71**（语法过了，apply 被宿主拒）+ 故意写坏 **exit 65 / `unbound variable`**；两条都固化成自动化用例（判据有效性由反例用例保证）
- [x] **T8.6 测试**：`SandboxBoundaryTest` 14 → 27（`/dev/null`、软链规范化、wrap 失败即 fail-closed、`derive` 写根口径、profile 形态与规则顺序、SBPL 转义、多写根、**profile 被内核解析器接受（macOS 真机）**、语法错可检出（反例）、绝对路径校验、`/` 逃生门、收窄不能放开、Landlock wrap 形状与写根往返）；新增 `LandlockScopeTest` 5 条（`@EnabledOnOs(OS.LINUX)`，非 Linux 上**跳过而非通过**）
- [x] **T8.7 Linux Landlock 后端（代码在位，暂不验证 → 默认不装配）**：`LandlockScope`（JDK 25 FFM 直调 4 支 syscall/libc，ABI V1/V2/V3 分档，`PR_SET_NO_NEW_PRIVS` 前置）+ `LandlockLauncher`（重新执行自己的 java 启动器：先套约束再起命令，失败 `exit 125`）；**未在 Linux 上验证 → `supported()` 不认它 → SDK 不缺省装配**
- [ ] **T8.8 Windows 后端**：未开工（机制不同：低完整性 token + Low 标签/写 ACE + Job Object；且 `LocalRunner.SHELL="/bin/sh"`、`ResourceLimits.shellSnippet()` 的 `ulimit` 前缀都是 Unix 假设 → Windows 上 shell 工具当前根本跑不起来）。**需要先有 Windows 验证环境**，8–12 人日量级
- [ ] **T8.9 真机验收**：macOS **强制效果**（需允许 `sandbox-exec` 的主机；profile 语法层已在本机验证）—— **Linux/Windows 按口径暂缓**
- [x] **T8.10 Go 的动态 Scope 已对位（Q2′）**（2026-11-07 读 Go 源码后细化、2026-11-07 实施）：Go 的 `Local.Scope`（函数，每次调用现取）在 Java 侧缺失 → 会话里 `grant_access` 新授权的目录 **shell 仍写不了**（Go 用 `ScopeFunc` 让文件 jail 与 shell 沙箱共用同一份根集合，正是为了避免这个错位）。补法：`LocalRunner` 加 `pathScopeSupplier`（每次调用现取）+ `PathScopeFactory`（按平台现造 scope）；数据源现成（`RootSet` 已是活根集合）。**Go 的请求期 `Request.PathScope` 不补**（Go 自己的 shell 工具也不传它，不是真缺口）→ 登记为有意差异（D-J8-7）
- [x] **T8.11 Q1/Q5：显式出口 + 装配期探测**（2026-11-07 实施）：门面 `pathScope(PathScope)` / `noPathScope()` / `pathScopeProbe(PathScopeProbe)`；探测不通 → **装配期报错**并给两条出路（换机器 / 显式关闭）；探针可注入（SDK + Starter 的 `PathScopeProbe` Bean）；Starter 属性 `mos4j.path-scope=auto|disabled`；CLI 开关 `--no-path-scope`
- [x] **T8.12 Q4：门面协议旋钮**（2026-11-07 实施）：`requireFinish(Boolean)`（只对 Gemini 生效，其他协议/宿主自带模型 **fail-fast**）+ `maxTokens(Integer)`（模型级缺省，走 `sdk → Config → ReActPlanner → Request`）；Starter 属性 `mos4j.require-finish` / `mos4j.max-tokens`
- **落地**：2026-11-07 全量验证 —— 默认 reactor **543 通过 / 0 失败 / 6 跳过**（12 个测模块）；`-Pstarter` **560 / 0 / 6**；12 模块依赖审计 `BUILD SUCCESS`（FFM 是 JDK 自带，**零新增依赖**）；C6 扫描均 0；**macOS profile 语法真机验证 exit 71 / 反例 exit 65**；真实行为探针见 `docs/contract/J8-STATUS.md` §5。**测试自身抓到两个真 bug**：packed 结构体用 `withByteAlignment(1)` 会在类初始化时抛异常；libc 绑定写在类静态初始化里会在 macOS 上直接炸（`prctl` 不存在）→ 改为嵌套懒加载 holder
- **Q1–Q8 实施后的复验（2026-11-07）**：默认 reactor **567 通过 / 0 失败 / 7 跳过**（12 个测模块）；`-Pstarter` **589 / 0 / 7**（13 个测模块）；12 模块依赖审计全 `No dependency problems found`；C6（`src/main` + `src/test`）spring=0 / regex=0；裸 NUL=0。日志：`.j7log2/final2-default.log`、`.j7log2/final2-starter.log`、`.j7log2/final-dep-audit.log`（**这是 Q1–Q8 批次的当时基线；最新基线见 §14：默认 633 / starter 655 / MCP 704**）

**明确不做**（本轮）：Windows 后端；Linux 缺省装配（未验证）；沙箱内的读限制（只收窄写）；**Go 请求期 `Request.PathScope`**（Go 自己的 shell 工具也不传它 → 登记为有意差异 D-J8-7，不是缺口）。

---

## 14. 与 Go 的能力缺口收口批次（2026-11-07）

> 起因：一次逐项对位审计（不靠记忆，靠读 Go 源码 + 读 Java 实现）列出与参考版的主要缺口；
> 用户拍板「全来」。本节只记代码与测试，**发布收口（Version API、签名、Central）另立**。

- [x] **T14.1 policy 可见性接线**：`PolicySlot`（`AtomicReference<ToolNamePolicy>` **单一状态源**）同时服务**模型可见性**与**运行时守卫**——两份名单各写一遍就会出现「模型看得见却调不动」或「看不见却能调」。`Agent.setPolicy(...)` 热替换只换 policy 层，**不覆盖 MCP hidden 槽**（槽是 AND 叠加、具名独立）。守护：`PolicyVisibilityTest`（7 条）
- [x] **T14.2 ChatModel 装饰器**：`ChatModelDecorator`（统一接口）+ `LoggingChatModel` / `TimeoutChatModel` / `FallbackChatModel`；**显式嵌套**，不引入隐式全局中间件链（顺序由调用方决定）。Timeout = 协作式取消（外部取消优先于超时）；Fallback = 只在主模型**运行时失败**时降级（`CancellationException` 不降级）；能力取并集。**Cache 按用户口径后置**。守护：`ChatModelDecoratorsTest`（11 条）
- [x] **T14.3 运行期模型目录**：`ModelOption`（ID / 标签 / 模型）+ `SwitchableChatModel`（`AtomicReference`）+ `ModelCatalog`（保序、重复 ID 与未知 ID **fail-closed**）；切换**下一轮生效**；**凭据只留在模型对象里**，不进快照与公开描述。守护：`ModelCatalogTest`（9 条）
- [x] **T14.4 Describe 快照 + `Agent.close()` + `mcp_servers` 分节**：`DescribeContributor`（按需模块 → 默认模块的**槽**，方向不能反）+ `Config.closer(...)` + `Agent implements AutoCloseable`（幂等、逐个关、关不掉不拖垮其余）；`PromptSections` 中心顺序加入 `mcp_servers`（技能清单 → MCP 服务器摘要 → 工具指引）。守护：`AgentCloseTest`（4 条）、`McpKitWiringTest`（4 条）、`PromptSectionsTest`（17 条）
- [x] **T14.5 发布收口（Version API + 发布清单 + 发布说明草稿）**（2026-11-07）：
  - **对外 Version API**：`net.hegq.mos4j.core.Version`（`VERSION` 常量 + `version()`）+ `Mos4j.version()` + CLI `--version`；**版本号真源 = 父 POM 的 `<version>`**，`VersionTest` 机械对齐（漏改 → 变红）；不含构建时间戳（可复现构建）。守护：`VersionTest`（3 条）、`MainTest.versionExitsZeroAndPrintsTheVersion`
  - **发布清单**：`docs/release.md`（发布物、版本策略、发布前机械门、**还缺什么**、发布步骤）——如实登记缺什么
  - **发布配置（已推进）**：父 POM 新增 `release` profile（`maven-source-plugin` 3.3.1 + `maven-javadoc-plugin` 3.6.3 + `maven-gpg-plugin` 3.2.4，**默认不激活** → 默认构建零影响）+ `<scm>` 元数据；**许可证 MIT**（2026-11-07 用户拍板）→ 仓库根 `LICENSE` + POM `<licenses>`。**发布目标已裁决**（2026-11-07 用户：先发**内部私服**，Maven Central 暂缓）→ 父 POM 新增 `internal-publish` profile（`distributionManagement`，**地址与仓库 id 由 `-D` 注入、不写死**；未注入即 fail-closed）。**仍缺且刻意不写**：私服地址与账号、GPG 密钥（均属环境，不入库）
  - **发布说明草稿**：`CHANGELOG.md`（0.1.0 未发布，按批次写好 + 已知边界）
  - **冻结清单口径钉死**：`FieldNameContractTest` 新增 2 条（**绝对基线**：80 条 / 71 名 / 名字集合摘要 `3d35911d…`；文档副本与 classpath 基线**逐字节一致**）。**口径澄清**：文档里的 `3d35911d…` 是「<b>唯一名字集合</b>按字典序用 `\n` 拼接后的摘要」，**不是清单文件的字节摘要**（后者是 `aeb48e08…`）——两者都有人算过，现在写清了
- **落地**：2026-11-07 全量验证 —— 默认 reactor **633 通过 / 0 失败 / 7 跳过**（12 个测模块）；`-Pstarter` **655 / 0 / 7**（13 个测模块）；`-Pmcp` **704 / 0 / 7**（13 个测模块）；13 模块依赖审计全 `No dependency problems found`；C6（spring / regex）均 0；裸 NUL 字节 0。日志：`.j7log2/rel4-default.log`、`.j7log2/rel4-starter.log`、`.j7log2/rel5-mcp.log`

**明确不做**（本轮）：装饰器 `Cache`；Windows 后端；Starter 接 MCP；模型目录的凭据持久化（凭据只在模型对象里）。

### 14.6 能力缺口收尾批次（2026-11-07）

- [x] **T14.6.1 Go 原测试名补抄**：`docs/contract/INVARIANT-TESTS.md` 新增 §3.7，把本批新增机制（policy 可见性 / 模型目录 / 装饰器 / deferred 同轮可见 / MCP×policy / skill）的 **Go 原测试名逐字**列出并对位 Java 用例
- [x] **T14.6.2 deferred 工具同轮再声明**：核实 `ReActDriver` **每轮决策前重取工具清单**（与 Go 同口径）→ 行为本就成立，**补 MCP 层的证明**：`McpDeferredVisibilityTest`（2 条：DEFERRED 档可被 `tool_search` 搜到、激活后同一次 run 的下一次请求即声明、真能调上游）
- [x] **T14.6.3 结果投影口径收紧**：占位诊断**按类型分开**（image / audio / resource / resource_link / 未知）；原始 JSON 上限 512 → **2048**（对齐 Go 的 `maxOpaqueJSON`）；新增 `McpCallResult.opaqueParts()` / `textContent()`；参数不是 JSON 对象、上游无结果 → **fail-closed**（协议层）。守护：`McpResultProjectionTest`（9 条）+ `McpToolAdapterTest` 口径更新
- [x] **T14.6.4 streamable-http 真服务器 E2E**：官方 SDK 服务端只有 stdio 与 HttpServlet 两族 → 引入**测试作用域**的嵌入式 Jetty 12.0.36，用官方 SDK 的 servlet 传输起一台**真的** MCP 服务器，走完 initialize / 会话头 / tools/list / tools/call。守护：`McpHttpServerE2ETest`（3 条）。**踩坑**：Jetty 版本要整族一致（`jetty-ee10-servlet` 12.1.x 的传递依赖是 12.0.x 的 core，混用会 `NoSuchMethodError`）
- [x] **T14.6.5 CLI `--skills DIR`**（可重复）：技能清单进系统提示词（会话日志不记 system prompt）。守护：`MainTest.skillsDir_isWiredIntoTheSession`（真 HTTP 回放，断言技能清单进了**模型请求体**）
- [x] **T14.6.6 技能并发 reload 压测**：`SkillCatalogConcurrencyTest`（4 虚拟线程 × 10 轮并发 reload + 并发读，断言不出现重名 / 空快照 / 异常）——**自选加固**，不是 Go 对拍缺口（Go 侧 reload 用例都不是并发的）
- **落地**：2026-11-07 全量验证 —— 默认 reactor **633 通过 / 0 失败 / 7 跳过**（12 个测模块）；`-Pstarter` **655 / 0 / 7**（13 个测模块）；`-Pmcp` **704 / 0 / 7**（13 个测模块）；13 模块依赖审计全 `No dependency problems found`；C6（spring / regex）均 0；裸 NUL 字节 0。日志：`.j7log2/rel4-default.log`、`.j7log2/rel4-starter.log`、`.j7log2/rel5-mcp.log`
  - 上述基线**已包含**本批新增用例（MCP 14 条 = 2 + 9 + 3，SDK 1 条，tool 1 条）

### 14.7 内部私服发布配置（2026-11-07）

- [x] **T14.7.1 发布目标裁决**：用户拍板 **先发内部私服**，Maven Central **暂缓** → 不写 OSSRH / Central Portal 的插件与地址（两条通道的插件不同，没核实过的版本号只会让发布在最后一步失败）
- [x] **T14.7.2 `internal-publish` profile**：父 POM 新增 `distributionManagement`（releases / snapshots 两个仓库）；**地址与仓库 id 由命令行 `-D` 注入**（`mos4j.distribution.releaseUrl` / `snapshotUrl` / `releaseRepoId` / `snapshotRepoId`），**仓库里不写死任何环境信息**；两个 URL 属性**故意无默认值** → 未注入即 **fail-closed**（deploy 带着未解析的属性名失败，不会默默发到某个默认地址）
- [x] **T14.7.3 与 `release` profile 正交**：`-Prelease` 管源码 / javadoc 附件 + GPG 签名，`-Pinternal-publish` 管上传地址；两者一起用：`-Prelease,internal-publish deploy`；两个 profile **默认都不激活** → 默认构建零影响
- [x] **T14.7.4 文档同步**：`docs/release.md`（状态、缺口表、发布步骤）、`REVIEW-SHEET.md` B18、`INVARIANT-TESTS.md` §4、`CHANGELOG.md`、README
- **仍需人提供**：私服地址、账号（写 `~/.m2/settings.xml` 的 `<server>`，id 要与仓库 id 对上）、GPG 密钥（或决定 `-Dgpg.skip=true`）；**人工评审签字 95 条**与 **Seatbelt 真机验收**也仍待完成
- **验证**：`help:effective-pom -Pinternal-publish`（未注入 → URL 保持未解析属性名）与注入后的地址替换，均实测通过

---

## T14.8 Go 差异补齐与逐行复核（2026-11-07）

> 背景：第一轮源码级初查识别 10 处 Go↔Java 差异，用户选定**只补 #5 / #7 / #9**；本批补齐这三项，随后**逐行复核** Go 的 `agent/driver/driver.go`、`session/derive.go`、`session/state.go`、`llm/registry.go`、`llm/wrap.go`、`agent/prompt/prompt.go`、`mos.go`、`defaults.go`、`subagent.go` / `resume.go` / `prior.go`，新增 3 处差异登记。

- [x] **T14.8.1 压缩三开关（#5）**：`CompactionFailurePolicy`（`FAIL_CLOSED` / `SKIP_AND_CONTINUE`）+ `CompactionService.DEFAULT_SUMMARY_TIMEOUT = 3 分钟`（`Duration.ZERO` = 不限、**负值拒绝**）+ `Mos4j.Builder.disableCompaction(boolean)`（与已装压缩器冲突 → **fail-fast**）；压缩失败**不写** `compaction` 事件（冻结清单无 `failed` 字段，半截事件会破坏投影），只经 `onCompactionFailure` 回调交给宿主；摘要超时经虚拟线程隔离。守护：`CompactionTimeoutTest`（4 条）、`ContextFlowTest`（8 条）、`Mos4jTest` 3 条
- [x] **T14.8.2 上下文文件装配（#7）**：`ContextFiles` 改成 Go 同口径（候选名 `AGENTS.override.md` > `AGENTS.md` > `AGENTS.MD` > `CLAUDE.md` > `CLAUDE.MD`；扫描顺序 = 全局目录 `~/.mos` → 由外向内的祖先目录 → 工作目录；真实路径去重；去 BOM；缺目录 fail-closed；坏文件记 warning 并试下一个候选；预算 32KB、行边界裁剪、不切开 UTF-8）；缺省**不向上递归**（`maxDepth=0`）；SDK 门面六个方法 + Starter `mos4j.context-files.*`；内容进静态系统提示词，warnings 进 Describe caveats。守护：`ContextFilesTest`（16 条）、`Mos4jTest.contextFilesAreWiredIntoTheSystemPrompt`、starter 2 条
- [x] **T14.8.3 运行期根目录管理（#9）**：`Agent.addRoot/addReadRoot/addWriteRoot/removeRoot/roots`；根区分 `readable` / `writable`（只读根不能写、只写根不能读）；`RootSet.remove` 拒绝移除锚点根与未知根；文件工具按操作类型解析（`resolveForRead` / `resolveForWritePath`）；**shell 写范围只取 `writable` 的根**（只读根不进写范围，对齐 Go 的 `RootsFor(OpWrite)`）。守护：`RootSetTest`（13 条）、`RootManagementTest`（3 条）、`Mos4jTest.rootsCanBeManagedAtRuntime`、`DynamicPathScopeTest.readOnlyRootsDoNotReachTheShellWriteScope`
- [x] **T14.8.4 逐行复核与差异登记**：新增 `docs/contract/GO-DIFF.md`（读了什么 / 汇总 / 缺口明细 / 语义差异 / 维护规则）；未实现项由 7 项增至 **10 项**（新增 #11 取消原因、#12 运行期可调参数、#13 `llm.WithCache`）；评审表补 **B21 / B22 / B23**（共 99 条判定项，**95 条待签**）；有意差异登记为 **SI-39…SI-42**；文档同步 `API.md` §3.14、`SELF-INVENTED.md`、`INVARIANT-TESTS.md` §3.8、`CHANGELOG.md`、README
- **本轮不实现**：#1 / #2 / #3 / #4 / #6 / #8 / #10 / #11 / #12 / #13（登记为 backlog；#1 子代理与 #2 续跑建议排在发布后第一梯队）→ **已被 T14.9 全部补齐（2026-11-08）**


## T14.9 Go 差异 13 项全部补齐（2026-11-08）

> 背景：T14.8 只补了 #5 / #7 / #9，其余 **10 项**登记为 backlog（#1 子代理、#2 续跑、#3 审批先验、#4 会话派生读、#6 协议注册表、#8 提示词构建器、#10 示例集、#11 取消原因、#12 运行期参数、#13 本地缓存）。本批把 **13 项全部补齐**（含 T14.8 的三项）。**口径不变**：语义重写，Go 原测试名逐字对位，事件字段名清单**不动**。
> 文档落点：[`GO-DIFF.md`](contract/GO-DIFF.md)（汇总与逐条语义）、[`API.md`](contract/API.md) §3.15（公开 API）、[`SELF-INVENTED.md`](contract/SELF-INVENTED.md) SI-43…SI-51、[`INVARIANT-TESTS.md`](contract/INVARIANT-TESTS.md) §3.9（Go 原测试名对位）、[`INVARIANT-TEST-MAP.md`](contract/INVARIANT-TEST-MAP.md) F-14…F-23。

- [x] **T14.9.1 子代理（#1）**：core 新增 `ToolContext`（轮次 / session id / 取消令牌；`Tool.execute(String, ToolContext)` 默认回退旧签名）；tool 新增 `tool/subagent` 全套（`SubAgentCatalog` / `SubAgentDefinition` / `SubAgentFrontmatter` / `SubAgentTool` / `SubAgentTools` / `SubAgentReceipt` / `SubAgentStatus` / `SubAgentReader`）；driver 新增 `SubAgentSessionFactory` + `DefaultSubAgentRunner`；SDK 门面六个方法（`subAgents` / `subAgentDirs` / `subAgentReader` / `subAgentMaxCatalogBytes` / `subAgentTimeout` / `subAgentRunner`）。口径：独立会话、工具面 = 声明白名单 ∩ 父可见集、恒定排除 `subagent__*` 与 `tool_search`、固定 JSON 回执、失败转普通工具结果、清单进静态系统提示词。守护：`SubAgentCatalogTest` 12 / `SubAgentToolsTest` 12 / `SubAgentToolTest` 11 / `SubAgentFlowTest` 7 / `Mos4jTest` 4
- [x] **T14.9.2 续跑（#2）**：`ResumeOptions`（`latest` / `ofTurn` / `withCalls`）+ `NothingToResumeException`（checked）+ `LoopDriver.resume(...)` / `Agent.resume(...)` / `Mos4j.resume(sessionId, ...)`；沿用原轮次号、载荷原样重放、走普通 ExecPath 安全链、与普通轮共享同一个 ReAct 循环、无可续时保持挂起。守护：`ResumeTest` 9
- [x] **T14.9.3 审批先验（#3）**：core 的 `ApprovalPrior` 只读 SPI + session 的 `SessionApprovalPrior` + `ApprovalOutcome.reusable()`；复用条件 = 同轮 + 同 call id + 同工具名 + 仍悬空；只有 `APPROVED` / `REJECTED` 可复用；复用时签发新审批 id、旧 id 写进 `approval/asked.reason`（**不新增 `reusedFrom` 字段**）；未装审批通道仍 fail-closed。守护：`SessionApprovalPriorTest` 9 / `ApprovalPriorTest` 6
- [x] **T14.9.4 会话派生读（#4）**：`Session.pendingApprovals/approvalOutcome/approvalDecision/interruptedTurn/hangingCalls` + `HangingCall`；**纯读**（不写日志 / 不改状态 / 不推进序号 / 不新增事件类型）；审批按 id 配对、悬空按 call id 配对、空 call id 不算悬空。守护：`SessionDerivationTest` 8
- [x] **T14.9.5 协议注册表（#6）**：`ModelRegistry`（`register` / `create` / `names` / `contains` / `size`），配置形状 `Map<String,String>`，只做「名字 → 工厂」映射并生产裸 `ChatModel`；同名覆盖、未知名字 fail-closed 并列已注册名。守护：`ModelRegistryTest` 8
- [x] **T14.9.6 可注入提示词构建器（#8）**：`Config.prompt(...)` / `Mos4j.Builder.prompt(...)` 与整串 `systemPrompt(...)` **互斥**；框架在宿主 Builder 的**副本**上添加 `context` / `skills` / `subagents` 分节（宿主那份不动；同名段冲突明确报错）；中心顺序加 `subagents`。守护：`PromptBuilderTest` 6 / `PromptSectionsTest` 16
- [x] **T14.9.7 取消原因（#11）**：`CancellationToken.cancel(Throwable)` / `cause()`；首次原因生效（先到先得）；未取消或无因 → `null`；原因进 `turn/end.error` 与 driver 异常；**不新增冻结事件字段**。守护：`CancellationTokenCauseTest` 8 / `RuntimeKnobsTest.cancellationReasonReachesTurnEndAndTheThrownError`
- [x] **T14.9.8 运行期可调参数（#12）**：`RunContext` 的并发 / 轮数上限改为 `IntSupplier`（每轮现取）+ `Agent.setConcurrency/setMaxDecisionRounds` + 参数级 `ParamPolicySlot`（`Agent.setRules`）；参数级规则必须**装配期先装过** `ParamPolicy`，否则 fail-closed；名字级与参数级槽状态独立。守护：`RuntimeKnobsTest` 5
- [x] **T14.9.9 本地缓存装饰器（#13）**：`CachingChatModel(ChatModel, Duration)`；只缓存非流式成功结果；`ttl<=0` 不过期；取消先于命中；失败 / 空响应不缓存；命中返回同一 `Response` 对象；缓存键覆盖完整请求上下文（schema 键递归排序后哈希）；**与服务端 prompt cache 不是一回事**。守护：`CachingChatModelTest` 10
- [x] **T14.9.10 示例程序集（#10）**：`examples/` 下 7 个示例模块（`minimal` / `chat` / `agents` / `skills` / `subagent` / `recovery` / `mcp`）+ 共享 `examples/testkit`（脚本化模型替身，仅 test scope）+ 每个目录一个 README；**独立 `examples` profile**（不进默认 reactor，MCP 示例再叠 `-Pmcp`）；依赖逐模块显式声明（不靠传递依赖「恰好能编译」）。守护：examples 28 条 + `StubModelTest` 5 条
- [x] **T14.9.11 文档登记与评审表更新**：`GO-DIFF.md`（13 项全绿表 + 逐条落点 + 新的有意差异）、`API.md` §3.15（十张 API 表）、`SELF-INVENTED.md` SI-43…SI-51、`INVARIANT-TESTS.md` §3.9（Go 原测试名逐字对位）、`INVARIANT-TEST-MAP.md` F-14…F-23、`REVIEW-SHEET.md`（SI-43…SI-51、B19 改写、B21…B23 改写为「已补齐」、新增 B24 / B25；共 **110 条**判定项、**106 条待签**）、`CHANGELOG.md`、README
- [x] **T14.9.12 全 profile 回归**：默认 **775 / 0 / 7**、`-Pstarter` **799 / 0 / 7**、`-Pmcp` **846 / 0 / 7**、`-Pexamples` **28 / 0 / 0**、`-Pmcp -Pexamples` **31 / 0 / 0**；13 模块 + examples 8 模块 `dependency:analyze` 无告警。日志：`.j7log2/rel9-*.log`
- [x] **T14.9.13 CI 补位**：新增 `examples` job（`-Pexamples verify` + `-Pmcp -Pexamples verify` + examples 依赖审计）；C6 源码扫描范围从 `src/main` 扩到 **12 个 SDK 模块的 `src/main` + `src/test`**（实测仍为 0）
- **本批不做**：跨语言**回放比对**（两边会话日志同输入对照）——机器只能证「同名测试存在」，证不了「断言等价」；登记为 B25（需人做）

## T15 SDK 由十二模块合并为六模块（2026-11-08）

> 动因：模块粒度过细（十二个），宿主引一次依赖要理解十二个坐标；按能力族收敛后交付面更清楚。
> **决策口径**（用户 2026-11-08 确认）：`core` / `model` / `runtime` / `tool` / `session` / `agent` 六个；
> `mos4j-llm` 改名 `mos4j-model`；MCP 并入 `mos4j-tool`（包路径保留 `net.hegq.mos4j.mcp`）；
> 官方 MCP SDK 设为 **optional**；根 `-Pmcp` profile 取消；Starter 与 examples 保持独立按需。

- [x] **T15.1 `mos4j-llm` → `mos4j-model`**：`git mv` + 包路径 `net.hegq.mos4j.llm.*` → `net.hegq.mos4j.model.*`；原 `llm.model` 子包上提（消除 `model.model`）；测试资源 `/llm/…` → `/model/…`；`FakeLlmServer` → `FakeModelServer`（文件同步改名）。守护：`L1CorpusIntegrityTest` / `ModelRegistryTest` / `UsageJsonTest`
- [x] **T15.2 源文件归族**：`driver` / `execpath` / `agent` / `sdk` / `cli` → `mos4j-agent`；`context` → `mos4j-session`；`hook` / `policy` / `mcp` → `mos4j-tool`；`fs` / `sandbox` → `mos4j-runtime`；`core` / `model` 保持
- [x] **T15.3 MCP ↔ Agent 环解**：`DescribeContributor` 从 `net.hegq.mos4j.agent` **下沉到 `net.hegq.mos4j.core`**（零依赖共享 SPI，只依赖 `java.util.List`）；3 个 MCP×Agent 集成测试移到 `mos4j-agent` 的 `net.hegq.mos4j.agent.mcp` 包
- [x] **T15.4 六模块 POM**：依赖方向无环（`core` 无内部依赖；`model → core`；`runtime` 无内部依赖；`tool → core/model/runtime`；`session → core/model/runtime`；`agent → core/model/runtime/tool/session`）；官方 MCP SDK `optional`；`mos4j-tool` 窄 enforcer 覆盖（只放行 `org.slf4j*`，父 POM 禁列不动）
- [x] **T15.5 边界门改写**：`BoundaryRulesTest` 从**模块级**改为**包前缀级**（能力层包不得 import `agent`/`driver`/`sdk`/`cli`），另加「默认 reactor 恰为六个模块」的门；**做了负向验证**（故意注入违规 import → 门变红并指出位置 → 撤回恢复）。守护：`BoundaryRulesTest` 7
- [x] **T15.6 CI 补位**：C6 扫描范围改为 **6 个 SDK 模块的 `src/main` + `src/test`**；删除根 `-Pmcp` job；examples job 改为 `-Pexamples` + `-Pexamples,mcp`；依赖审计 `-pl` 列表改为六模块（单行）
- [x] **T15.7 文档同步**：README / CHANGELOG / API / GO-DIFF / SELF-INVENTED（新增 **SI-52**：官方 MCP SDK 的 SLF4J 例外改挂 `mos4j-tool`）/ REVIEW-SHEET（新增 **B26**：模块合并后依赖方向由 Maven 图降为包前缀门；共 **112 条**判定项、**108 条待签**）/ INVARIANT-TESTS / INVARIANT-TEST-MAP / MCP-STATUS / release / starter 文档 / examples README；历史批次文档（J*–STATUS / tasks / plan / execution / questions）加「布局说明（2026-11-08）」横幅，**保留历史原文**
- [x] **T15.8 全 profile 回归**（六模块合并后实跑）：默认 **846 / 0 / 0 / 7**、`-Pstarter` **870 / 0 / 0 / 7**、`-Pexamples` **871 / 0 / 0 / 7**、`-Pexamples,mcp` **874 / 0 / 0 / 7**（示例自身 25 / 28 条）；6 个 SDK 模块 + starter + examples 8 模块 `dependency:analyze` 无告警；C6 spring=0 / regex=0；裸 NUL=0。日志：`.j7log2/merge-*.log`
- [x] **T15.9 用例不丢的核对**：逐测试类比对重构前后（`llm` → `model` 归一后），**用例数不一致 0 条**、无旧有新无的类；增量 = 71 条（正是原 `-Pmcp` 的 MCP 模块用例数），说明 MCP 进默认 reactor 而非丢测试
- **本批不做**：跨语言**回放比对**（B25，需人做）；**Seatbelt 真机 apply 验收**（需换环境）；**内部私服 deploy**（需地址与凭证）

## T16 web 工具与能力位对齐（2026-11-09）

> 动因：逐项核对时发现「13 项差异全部补齐」的声明**未覆盖 `tool/web`**，
> 旧文档的「✅ 完全一致」只对工具名成立。本轮补入 **GO-DIFF #17 / #18 / #19**。

- [x] **T16.1 `web_search` 参数与回执形状对齐 Go**（GO-DIFF #17）：新增 `queries[]`（1–4 并行搜索 + URL 去重合并），`query` 降为单条容错；`limit` 缺省与上限都是 **8**（原 5 / 10）；回执改为结构化 map（`queries`/`summary`/`note`/`sources`/`count`/`truncated`/`content`）
- [x] **T16.2 web_search 失败语义翻案**：provider 整体失败 → **工具错误**（`ToolException`，对齐 Go `web_search 失败: %w`）；只有「部分查询失败」才保留结果 + `note`；全部失败且零结果 → `web_search 失败: 全部查询都失败（…）: …`。**旧口径「非 2xx 是结果不是错误」作废**
- [x] **T16.3 `SearchProvider` 接口改多查询形状**（**破坏性变更**，已获用户批准）：`search(List<String>, int) → Outcome`；单查询厂商用 `SearchProvider.Single` + `WebSearchTool.of(...)`（虚拟线程并行 + 去重 + 部分失败容忍）；删除 `WebSearchParams`（`mv` 至 `.j7log2/`）
- [x] **T16.4 `web_fetch` 抽出可注入 `Fetcher`**（GO-DIFF #18；**已被 T17 整套取代**——本行的 `FetchRequest` / `lastReadTruncated()` / `name()="pinned"` / 构造器形状均已不存在，保留作批次记录）：新增 `Fetcher` 接口（`name()` + `fetch(FetchRequest)` + 默认 `lastReadTruncated()`）；`WebFetchTool.FetchRequest(uri, resolved, timeout, maxBytes)`；`PinnedConnector` 从「唯一实现」降为**缺省实现**（`implements Fetcher`，`name()="pinned"`）；构造器 `(PinnedConnector,int)` → `()` / `(Fetcher)` / `(Fetcher,int)`。**换掉实现 = 换掉防线**
- [x] **T16.5 Anthropic 删 `STRUCTURED_OUTPUT`**（GO-DIFF #19）：Anthropic 协议无 `response_format`；**保留 `REASONING`**（Java 真实现：`reasoningEffort` → `thinking.budget_tokens` + `thinking`/`thinking_delta` 两通道）；Go 不声明属欠报
- [x] **T16.6 测试**：`WebToolsTest` 重写为 **18 条**（search 9 / fetch 7 / 公网边界 + Guideline 渲染）；`L1AnthropicScenariosTest` 新增 `a_capabilitiesHaveNoStructuredOutput`（→ 15 条）；`ToolContractTest` 参数期望改 `web_search → [queries, query, limit]`（required 期望改为空集：三参数都非必填）
- [x] **T16.7 文档同步**：GO-DIFF 新增 #17/#18/#19；API.md web 段重写（`SearchProvider` 多查询 + `Outcome`/`Single`、`Fetcher`、`WebFetchTool` 构造器）+「非 2xx」口径改「失败是工具错误」+ §4 文案表 web 两行重写；INVARIANT-TESTS §2 的 web 两行改正；J5-STATUS（失败模式表、T5.8/T5.9 条数、场景计数 8/8 → 9/9）；L3-SCENARIOS（L3-26 改写、新增 L3-28、后续编号顺移）；SELF-INVENTED SI-22 补「换实现 = 换防线」；CHANGELOG 新节；REVIEW-SHEET 新增 **B27**（共 **114 条**判定项、**110 条待签**）
- [x] **T16.8 全 profile 回归**：默认 **869 / 0 / 0 / 7**、`-Pstarter` **893 / 0 / 0 / 7**、`-Pexamples` **894 / 0 / 0 / 7**、`-Pexamples,mcp` **897 / 0 / 0 / 7**（106 个测试类）；依赖审计零告警；C6 spring=0 / regex import=0；裸 NUL=0；`git diff --check` rc=0；文档相对链接 0 断链。日志：`.j7log2/r4b-*.log`
- **本批不做**：**Gemini `responseFormat`**（无 Gemini 接口环境，缺口已确认并登记）；**Gemini 缺 `REASONING`** 的反向差异（同行缺口，待有环境时一并处理）；**web_fetch 回执的 `status_code`/`title`/`content_type` 字段与 HTML title 提取**（Go 有，Java 仍为文本块——已在 GO-DIFF #18 登记）

## T17 web_fetch 全对齐与传输层可测化（2026-11-09）

> 动因：用户要求「全对齐 web_fetch」。逐项核对 Go `tool/web/fetch.go` + `web.go` 后发现，
> 不只是缺 4 个特性（回执 map 化 / HTML→纯文本 / 默认值 / 缺 Content-Type 报错），而是**分层错了**：
> Java 把 SSRF 防线放在工具层，Go 全放在 `HTTPFetcher`——于是「换后端 = 换防线」在 Java 侧不成立（测试实证）。
> 另发现 Go 回执 map **无 `omitempty`**（6 键始终在）与 `Proxy.Type.DIRECT` 是**假钉住**。

- [x] **T17.1 防线下沉（架构级修正）**：五条防线（URL 校验 / 公网校验 / 地址钉住 / 同源重定向 / 体积超时）+ 内容归类 + HTML 洗涤全部下沉到 `PinnedConnector`；`WebFetchTool` 只做参数校验 / 字符截断 / 回执整形（对齐 Go 分层）。第一版把地址校验留在工具层，导致注入后端被拦死（`web_fetch 失败: 主机解析失败: x.dev`）
- [x] **T17.2 裸 Socket 真钉住**：`Proxy.Type.DIRECT` 会忽略代理地址、照常解析主机名 = 假钉住；`HttpURLConnection` / `HttpClient` 都无拨号钩子。改为手写 HTTP/1.1 GET（状态行 / 头 / chunked / gzip / 字节上限 / TLS-SNI + 证书校验）
- [x] **T17.3 回执 6 键固定 + 非 2xx 是结果**（回执 map 无 `omitempty`）：`url`/`status_code`/`title`/`content_type`/`truncated`/`content`；空标题发 `""`、`truncated` 发 `false`；404 带状态码正常返回。**旧「省略空值」与「非 2xx 抛错」两个口径均作废**
- [x] **T17.4 HTML → 纯文本**：新增 `HtmlText`（`title()` / `toText()` / `decodeEntities()`）；六条正则逐字移植 Go（RE2J）；十项命名实体 + 十进制/十六进制数值实体；两趟解码；逐行压空白
- [x] **T17.5 新公开面**：`FetchLimits` record（5MB / 10 万字符 / 30s / 5 跳 / UA，`defaults()` + `normalized()`）；`FetchResult` 顶层 record；`Fetcher`：`name() + fetch(String, FetchLimits)`（**破坏性变更**，旧 `fetch(FetchRequest)` 与 `lastReadTruncated()` 删除）；`Resolver` / `Dialer` 两个函数接口（对齐 Go 注入面）；`PinnedConnector.name() = "http"`
- [x] **T17.6 传输层真 socket 可测化**：`PinnedConnectorTransportTest` **22 条**（出站报文与 Host / chunked + trailer + 非法长度 / gzip / 头名大小写 / 字节与码点双上限 / 404 / 三类非文本与缺 Content-Type / 同源与跨源重定向 / 跳数上限 / 注入解析器仍拦私网 / 非 HTTP 响应）；`PinnedConnectorTest` **9** / `HtmlTextTest` 9 / `WebToolsTest` 回执重写 22
- [x] **T17.7 期望值以真 Go 运行为准**：`.j7log2/htmlref/`（`main.go` + `edge.go`，go1.27.0）真跑 Go 的 `htmlToText` / `extractTitle` / `decodeEntities`；`HtmlTextTest` 首版 4 条失败**全是手写期望值错**（实现零修改）。同时发现 **GO-DIFF #20**（Go 十六进制实体解码从不生效）与 **#21**（Go 代理对码点产 U+FFFD）
- [x] **T17.8 `WebFetchTool` 对齐 Go 执行序**：url 先 `trim` 再交后端；`url` 空 / `fetcher == null` 的检查与文案按 Go 原文
- [x] **T17.9 文档同步**：GO-DIFF #18 重写（分层 / 裸 Socket / 6 键 / 注入面）+ 新增 #20/#21；API.md web 段重写（新类型、构造器、五条防线、分层说明）；SELF-INVENTED SI-22 重写（五条防线 + 旧口径作废）；J5-STATUS（模块表、失败模式表、T5.9 条数、场景计数 9/9 → 11/11）；L3-SCENARIOS（L3-27 改写、新增 L3-31/L3-32）+ 传输层边界重写；INVARIANT-TESTS §2 line 12 + 新增 §3.11；CHANGELOG 新节；REVIEW-SHEET 新增 **B28**（共 **115 条**判定项、**111 条待签**）；release.md / MCP-STATUS 基线数字
- [x] **T17.10 全 profile 回归**：默认 **913 / 0 / 0 / 7**（109 个测试类）、`-Pstarter` **937**、`-Pexamples` **938**、`-Pexamples,mcp` **941**；依赖审计零告警；C6 spring=0 / regex import=0；裸 NUL=0；`git diff --check` rc=0。日志：`.j7log2/r7-*.log`
- [x] **T18 SSRF 内嵌地址漏判修复**（2026-11-09，真实公网验收发现）：
  - **T18.1 缺陷确认**：真实公网探针（`.j7log2/liveprobe/`）测出 `PublicAddresses.isPublic` 将 NAT64（`64:ff9b::7f00:1`）/ 6to4（`2002:7f00:1::`）/ Teredo（`2001::1:2:3:4`）/ TEST-NET / `0-8` / `224/4` 起整段全部判为公网；本机 DNS 给 `en.wikipedia.org` 返回 `2001::1` 时整条解析结果被当公网——**可直接绕过的 SSRF 路径**
  - **T18.2 期望值用真 Go 代码产出**：`.j7log2/goreal/`（直接复制 Go `tool/web/fetch.go` 改包名 + 最小类型）实测发现 Go 的四个内嵌分支**也永远返回 false**（`embeddedIPv4` 返 16 字节 → `isPublicIPv4` 首条 `v4[0]==0` 必中）；`64:ff9b::808:808`（内嵌 8.8.8.8）Go 也拒 → 登记 **GO-DIFF #22**
  - **T18.3 修复**：`PublicAddresses` 重写——IPv4 分支补齐 `0/8` / TEST-NET 三段 / `224/4` 起整段；IPv6 分支补 ULA / 链路本地 / 组播，并新增 `isEmbeddedV4Form`（IPv4-mapped / NAT64 两前缀 / 6to4 / Teredo）一律拒。对齐 Go 的**可观测行为**而非注释意图（按意图判会放行 Go 拒掉的地址 = 放松安全边界）
  - **T18.4 测试补齐**：`publicAddressClassification` 改为 Go `TestIsPublicIP` 完整清单（23 private + 4 public，逐条同时验 `isPublic` 与 `allPublic`）；新增 `embeddedIpv4VariantsAreRejectedRegardlessOfInnerAddress`（含内嵌公网地址也拒 + IPv4-mapped 公网照放）。**修正旧文档 §3.11 声称已覆盖但实际未覆盖的偏差**
  - **T18.5 回归与文档**：`mos4j-tool` **359 / 0 / 0 / 0**；四套 **913/937/938/941**（+1 = 新增测试）；GO-DIFF #22 + #18 守护用例计数、CHANGELOG、REVIEW-SHEET、MCP-STATUS、release.md、INVARIANT-TESTS §3.11 同步
- **本批不做**：**真实公网主机的端到端验收**（TLS / 反爬 / CDN 重定向均属未知，需真实网络）；**rebinding 真机对拍**（需恶意权威 DNS，登记 B25 / SI-22）；~~**Gemini `responseFormat`**（仍待环境）~~ → 已在 T19 修复
- [x] **T19 能力缺口补齐：流式出口 + Gemini 结构化输出**（2026-11-14）
  - **T19.1 缺陷确认**：逐项对照 Go 参考实现，两类缺口均是「下层全通、宿主侧接不上」：
    ① **流式出口断裂**——`RunContext.onChunk` 与 `ReActDriver.decide` 链路全通，但 `Config.Builder` / `Mos4j.Builder` 都没有 `onChunk(...)`，宿主能开 `stream(true)` 却拿不到任何增量（GO-DIFF #23）；
    ② **Gemini 声明了 `STRUCTURED_OUTPUT` 却不下发 `responseMimeType`/`responseSchema`**，与 GO-DIFF #19（Anthropic 多报）同类；额外发现 `GenerationConfig` 把未设置字段序列化成 `null`（Go 全字段 `omitempty`），实测旧报文为 `{"temperature":null,"maxOutputTokens":null}`。
  - **T19.2 流式接线**：`Config` 加 `onChunk` 字段/getter/Builder 方法；`Agent` 装配 `.onChunk(config.onChunk())`；`Mos4j.Builder` 加同名方法并链路到 `Config.Builder`。语义：只在 `stream(true)` 时被调；每增量块一次；调用线程同步执行；不装 = 增量丢弃。
  - **T19.3 Gemini 结构化输出**：`GeminiDtos.GenerationConfig` 改 4 字段 record + `@JsonInclude(NON_NULL)`；`GeminiChatModel.generationConfigOf` 按 `responseFormat.type()` 映射（`json_schema` → MIME + schema；`json_object` → 只发 MIME；`name` 无落点、不下发），对齐 Go `gemini.go:207-211`。
  - **T19.4 用例**：`L1GeminiScenariosTest` +5（出站报文断言）/ `ReActDriverTest` +3 / `Mos4jProtocolKnobsTest` +1（门面穿透）/ `ChatExampleTest` +1（示例级端到端），并让 `StubModel.chatStream` 真推增量。
  - **T19.5 回归与文档**：四套 **922/946/948/951**（均为 0 失败 / 7 跳过）；GO-DIFF #23 新增 + #19 连带项更新、API.md 门面签名、CHANGELOG 已知边界、REVIEW-SHEET / MCP-STATUS / release.md 基线同步
  - **本批不做**：与**真实 Gemini 服务**对括（离线报文断言已达；真实服务冒烟整体仍缺 API key）；Gemini 反向缺 `REASONING` 能力位（Go 自己也不发 `ReasoningEffort`，无行为可对齐）
- [x] **T20 对齐 Go v0.2.0 标签之后的三个行为修正**（2026-11-15）
  - **T20.1 基准校正**：Java 实际对标的是 **Go HEAD（0.3.0 待发布）**，比 v0.2.0 标签高。v0.2.0 的 100 个非测试 `.go` 文件所代表的能力面 Java 已全覆盖；但标签之后的 26 个提交中有三处 Java 未跟上（其余如 SubAgent / Resume / 派生读 / WithCache 早已补齐）。同批复核确认：OpenAI 流式 `reasoning` 兜底（`1a38678`）Java 已有。
  - **T20.2 `finishReason` 落日志（GO-DIFF #24，对齐 `c610f9f`）**：`Event` 加字段 + `Builder.finishReason(...)`；`EventJson` 按 `omitempty` 写（空串省略）；`Session.append`/`appendInMemory` 转手；`ReActDriver.appendAssistant` 从 `Action.finishReason()` 写入。**冻结清单经批准升版：80/71 → 81/72**（名字集合 `3d35911d…` → `ee43c9dd…`，文件字节 `aeb48e08…` → `a5938d52…`）。**不重抽整份清单**：重抽会带入 `session/derive.go` 4 条（SI-47 已登记语义）与 `reusedFrom`（SI-46 有意不并），只手工追加这一条。
  - **T20.3 空回复 fail-closed（GO-DIFF #25，对齐 `ff229ec`）**：`!hasToolCalls()` 分支先判 `blankAnswer`（`strip()` 后为空且无调用）→ `turn/end{reason:"error"}` + 抛新增的 `NoAnswerException`（SI-55），**不记 completed**；详情带三样（只有思维链 / `finish_reason` / 无工具调用）。
  - **T20.4 空回复不进投影（GO-DIFF #26）**：`Projection` 的 `ASSISTANT` 分支命中 `isBlankAnswer` 则 `continue`；**`lastAssistantSeq` 仍推进**（合成回执要继承它）。有工具调用的空正文 assistant **照常投影**（否则 `tool/result` 成无主孤儿）。
  - **T20.5 用例**：`ReActDriverTest` +5（16 条）/ `ProjectionTest` +3（9 条）/ 冻结清单四处守护同步（`FieldNameContractTest` 绝对基线、`FieldNamesTest` 键序列、`EventFieldNameGuardTest` 填键）。
  - **T20.6 回归与文档**：四套 **930/954/956/959**（均 0 失败 / 7 跳过）；GO-DIFF #24–#26 汇总+明细、SI-55、API.md 清单计数、CHANGELOG 已知边界与行为变更、INVARIANT-TESTS §3.5 再升版补记 + 绝对基线行、REVIEW-SHEET / MCP-STATUS / release.md / README 基线同步。
  - **本批不做**：跨语言回放（B25，需人做）；一次整份重抽清单（会夹带未批准的漂移）。
- [x] **T21 Spring Boot 3.5.16 → 4.1.2**（2026-11-18）
  - **T21.1 版本选择**：4.1 线最新稳定版 = **4.1.2**（Maven Central 实查；4.2 还在 RC）。4.1.2 = Spring Framework **7.0.10** + Jakarta EE 11。
  - **T21.2 代码改动：零**。`@AutoConfiguration` / `@ConfigurationProperties` / `EnableConfigurationProperties` / `ConditionalOn*` / `ObjectProvider` / `Environment` / `ApplicationContextRunner` / `AutoConfigurations` 全部兼容；`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 机制在 4.x 仍有效。starter 24 条测试 clean 后全绿。
  - **T21.3 连带影响：Jetty 工具链（真缺陷，已修）**。4.1.2 的 BOM 把 `jetty.version` 管到 **12.1.14**，而 `mos4j-tool` 显式钉的是 12.0.36 → 直接依赖 12.0.36 与 BOM 管的传递构件（`jetty-http`/`jetty-security`/`jetty-session`/`jetty-util`/`jetty-io`）混族。按项目已有口径「Jetty 整族一致」，两处均升到 **12.1.14**；MCP streamable-http 真服务器 E2E（3 条）+ `McpKitTest` + `SdkMcpClientE2ETest` 重跑全绿。
  - **T21.4 Jackson 不被覆盖（实测确认）**：4.1.2 BOM 管理 `jackson-bom 3.1.7`，我们用 **3.2.4**。因为父 POM 把 Jackson 声明在 BOM import **之前**，Maven「先声明者赢」→ `dependency:tree` 实测仍为 `tools.jackson.core:jackson-databind:3.2.4` / `annotations:2.22`。**不要为了「升级 Spring Boot 就顺手调 Jackson」去改声明顺序**（改了就会被降到 3.1.7）。
  - **T21.5 回归与审计**：四套 **930/954/956/959**（与升级前完全一致，无回归）；7 个模块（6 SDK + starter）`dependency:analyze` 零告警；enforcer 禁列（Guava / ORM / Lombok / Logback / SLF4J）仍生效（starter 只放行 Spring 的窄覆盖不变）；配置元数据 31 个属性正常生成。
  - **T21.6 文档**：CHANGELOG（升级说明 + 连带的 Jetty 变化 + Jackson 不被覆盖的提醒，并纠正 starter 属性数 26 → **31**）、`docs/spring-boot-starter.md`（BOM 版本 + Jackson 顺序警告）、INVARIANT-TESTS 与 MCP-STATUS（Jetty 12.1.14）。
  - **本批不做**：跟上 4.2（还在 RC）；不引入 Spring Boot 的 web/actuator 等外围模块（starter 只做装配）。
- [x] **T22 官方 MCP SDK 2.1.0 → 2.2.0**（2026-11-18）
  - **T22.1 版本事实**：2.2.0 **已正式发布**（不再是 2.2.0-M1/M2 里程碑版）；`mcp-core` 与 `mcp-json-jackson3` 两个构件均在 Central（实查 200）。原先 POM 注释里「2.2.0-M2 是里程碑版，不进默认路径」的描述已过时，一并改正。
  - **T22.2 代码改动：零**。编译直接通过；MOS4J 自己的契约层（`McpTransport` / `McpExposure` / `McpClient` / `McpToolAdapter`）封装有效，官方 SDK 类型未向外泄漏——升级没有穿透到公开面。
  - **T22.3 测试**：`mos4j-tool` **359 / 0 / 0 / 0**（含 MCP 62 条：`McpServerConfigTest` 7 / `McpManagerTest` 10 / `McpAuthTest` 5 / `McpResultProjectionTest` 9 / `McpKitTest` 4 / `SdkMcpClientE2ETest` 4（真 stdio 子进程）/ `McpToolNamingTest` 6 / `McpResourceToolsTest` 8 / `McpToolAdapterTest` 6 / `McpHttpServerE2ETest` 3（真 streamable-http 服务器））；四套 **930/954/956/959** 与升级前完全一致。
  - **T22.4 传递依赖跟随（范围不变）**：slf4j-api **2.0.20**（原 2.0.16）/ reactor-core **3.8.8**（原 3.7.0）/ json-schema-validator **3.0.8**（原 3.0.6）——三者仍在 SI-52 的例外范围内，**只跟版本走，不扩范围**；`dependency:analyze` 零告警。
  - **T22.5 文档**：CHANGELOG / README / MCP-STATUS（版本 + 新增依赖表 + 版本口径注）/ REVIEW-SHEET B17；`examples/mcp` 用 `${mcp.sdk.version}` 属性，自动跟随。
  - **本批不做**：不往 2.x 的 milestone/RC 测（只跟正式版）。
- [x] **T23 wire 层：协议无关的 SSE 分帧 + 流终止判据**（2026-11-18）
  - **T23.1 动因与选址**：eucp-ai（网关平台）需要把上游厂商协议**原样透传**给下游客户端——`event:` / `id:` / 多行 data 不能丢，行级「只挑 data 行」不够用。共用面 = **wire 层**（分帧 + 终止判据），建在 `mos4j-model` 的 `net.hegq.mos4j.model.wire` 子包 + `protocol/*` 包内 Rules 类（依赖方向决定：eucp-ai 是消费方，不能反向）。**统一模型投影层不共用**。拆独立 `mos4j-wire` 模块的触发条件：eucp-ai 要求不拖 model 层 / 出现第二个非 mos4j 消费方 / wire 需独立发版节奏。
  - **T23.2 分帧**：`SseEvent`（record：`event`/`id`/`data`）+ `SseEventReader`（WHATWG `text/event-stream`：空行派发、注释跳过、多行 data `\n` 连接、id 跨事件保留、BOM 剔除、字段值去一个前导空格）；**有意偏差**：EOF 时宽松派发未完成事件（对齐旧行级实现；「流算不算完整」交 `StreamTermination` 判定）。
  - **T23.3 终止判据显式化**：`StreamTermination<T>`（`observeRaw` / `observe` / `isFinal` / `streamIncomplete`，机制 M5）从三个 `*ChatModel` 私有循环抽到 `OpenAiStreamRules` / `AnthropicStreamRules` / `GeminiStreamRules`；三个 ChatModel 全部改走 `SseEventReader` + Rules（SDK 主路径实际消费，非 dead API）——**M5 行为零变化，L1 全量回归绿**。
  - **T23.4 决策记录**：① **不引厂商 SDK**（openai-java / anthropic-java / google-genai）——chat 线协议稳定且实现成本已付；引 SDK 破 I7 依赖纪律（SDK 基线仅 Jackson/RE2J/JDK）并带 Jackson 2 vs 3 冲突；MCP 引官方 SDK 的判据（协议重且演进）在此不成立。② **Spring AI 定位**：可选适配器之一，不进内核；默认内置零依赖协议适配（透传场景下适配器无用有害）。③ **eucp-ai 消费面**：`transport.*` + `wire.*` + `protocol/*` Config/Rules（将来按需加带 catch-all 的无损 DTO）；不含 `ChatModel` 及投影。
  - **T23.5 语料规范化**：11 份 SSE 语料补事件间空行（anthropic 8 / openai 1 / gemini 2）——旧语料靠逐行处理的宽容度存活，事件级分帧会把连续 `data:` 行合并成一个事件（JSON 解析炸 / `[DONE]` 检测失效）；现在全部是真实线格式。
  - **T23.6 测试与回归**：新增 `SseEventReaderTest` 11 条 + 三协议 Rules 终止单测 13 条（DTO 包级私有 → 测试住各协议包内）；`mos4j-model` **98 → 123**；默认 reactor **930 → 954**（113 个测试类，0 失败 / 7 跳过）；全仓 `./mvnw verify` 绿。
  - **T23.7 文档**：API.md 新增 §3.17（wire 层契约）；CHANGELOG 新节。
  - **本批不做**：eucp-ai 的无损 DTO（按其需求再做）；`mos4j-wire` 独立模块（触发条件未满足）；Spring AI 适配器（可选适配器之一，不做默认路径）。

- [x] **T24 `mos4j-model` 包布局整理：retry / catalog 子包**（2026-11-18）
  - **T24.1 动因**：根包混三类——纯抽象/值类型、retry 家族、catalog 三件套（28 类）；而 `wire` / `protocol` / `decorate` / `transport` 已是具名子包，看根目录读不出边界。`RetryingChatModel` 本质也是装饰器（对齐 `decorate` 的形态），`SwitchableChatModel` 是状态性转发壳——都不是「根级抽象」。
  - **T24.2 搬家**：retry 四个 → `net.hegq.mos4j.model.retry`（`RetryingChatModel` / `RetryPolicy` / `RetryPolicies` / `RetryExecutors`，后两仍包私有）；三个 → `net.hegq.mos4j.model.catalog`（`ModelOption` / `ModelRegistry` / `SwitchableChatModel`）；根包回落 **28 → 21**（剩余均为抽象/值类型 + 契约异常）。
  - **T24.3 决策记录**：`ModelTimeoutException` **留在根级**——它是宿主 catch 的契约异常（`TimeoutChatModel` 只是它的生产者），不是装饰器实现细节；其余回错位类不动（`ChatModel` / 值类型）。
  - **T24.4 影响面**：全限定名有 0 处外部消费（retry）；catalog 消费方 = `mos4j-agent` 的 `Agent` / `Config` / `ModelCatalog` / `sdk.Mos4j` + `ModelCatalogTest` / `SubAgentFlowTest` + `ModelRegistryTest`（含全限定名形式 —— 一并替换）。测试跟着包走（可见性决定位置）。
  - **T24.5 验证**：全仓 **995 用例 / 118 类，0 失败 / 7 跳过**；`./mvnw verify` 绿（含 `BoundaryRulesTest`——依赖方向未变）。
  - **本批不做**：不拆 `mos4j-model` 子模块；投影层与统一模型层不在这里分（`protocol` 已包住）；示例代码不动（无引用）。

- [x] **T25 模型族扩展第 1 批：公共底座 + kind 谱系 + 方言约定**（2026-11-19）
  - **T25.1 动因**：要接的模型不止 chat（百炼全谱：视觉理解 / omni / embedding / rerank / 文件解析 / TTS / ASR / 图像视频生成 / Realtime），而当前统一模型层是 **chat 单族**、无产物抽象、无异步任务抽象。**建设初始不怕破坏**——趁公共契约未固化，先把底座与分层口径定死，chat 族随后下沉。
  - **T25.2 底座四件套**（`net.hegq.mos4j.model` 根级，跨 kind 共享）：`Artifact`（sealed：`InMemory` 字节 + 防御性复制 + 按内容判等 / `OnDisk` 位置 + 大小 + 媒体类型）、`TaskHandle`、`TaskStatus`（`PENDING`/`RUNNING`/`SUCCEEDED`/`FAILED`/`CANCELED`/`UNKNOWN`）、`TaskPoller`（只定义「刷新一次」）。
  - **T25.3 决策记录**：① **两种产物形态用类型区分，不靠空值**（避免「既无内容也无位置」的半成品）；② **`InMemory` 相等性按内容**（record 默认按数组引用判，会把同一产物说成两个东西）；③ **二进制禁入 `Message.content`**（上下文会爆 / 审计记不下 / 可能带凭据跟着 prompt 走）；④ **`UNKNOWN` 不猜**（猜成功会拿空产物当结果，猜失败会误杀在跑的任务），且不算终态；⑤ **失败必带原因**，成功不得带原因；⑥ **底座不给退避循环**（轮询节奏与超时是宿主策略，同取消语义）；⑦ **产物不自己写文件**（写盘是宿主的权限边界）。
  - **T25.4 kind 谱系**（落点表）：chat（`model.chat`，T26 下沉）/ 视觉理解（**复用 chat**）/ 对话式 omni（**复用 chat**）/ embedding / rerank / 文件解析 / TTS / ASR / 图像生成 / 视频生成 / Realtime；生命周期五型：一次 JSON / 一次二进制 / SSE 单向 / WebSocket 双向 / 异步提交→轮询→取产物。
  - **T25.5 方言优先（关键决策）**：协议层目录 `protocol.<方言>.<kind>`——**第一维度是方言（wire family），不是平台**。兼容性是方言级的（OpenAI 方言一份覆盖 DeepSeek / Kimi / Qwen 兼容模式 / 豆包 / 智谱 / SiliconFlow / OpenRouter / vLLM / Ollama / 百炼兼容模式），按平台分 = 同一套线格式写 10+ 份适配器。决策树：有现成方言就用它 → 「方言 + 私有扩展」仍用该方言 + 扩展钩子 → 真独有才开平台原生方言包。平台差异三收口：`Config` + **方言扩展点（SPI，不允许 `if (provider.equals(...))`）** + 能力位覆盖；不等价处逐平台登记偏差（范式照 GO-DIFF）。
  - **T25.6 归位口径**：跨 kind 的留根级（`Usage` 家族 / `StatusError` / `ModelTimeoutException` / 新增四件套）；chat 专属的（`EmptyResponseException` / `StreamTruncatedException` / `StreamAbortedException` / `ChatModel` / `Request` / `Response` / `Message` 等）随 chat 族下沉（T26）。
  - **T25.7 测试与基线**：`ArtifactTest` 9 条 + `TaskHandleTest` 9 条；「mos4j-model」17 类 / **123** 用例 → **19 类 / 141 用例，0 失败 / 0 错误 / 0 跳过**；全仓 `./mvnw verify` 绿。
  - **T25.8 文档**：API.md 新增 §3.18（公共底座清单 / `Artifact` / `TaskHandle` / kind 谱系 / 方言约定 / 批次计划）；CHANGELOG 新节。
  - **T25.9 基线数字订正**：上一节（包布局整理）记的「17 类 / 140 用例」含**陈旧 surefire 报告**（旧包名的 `ModelRegistryTest` 8 条 + `RetryingChatModelTest` 9 条各被算两遍）——真实值 **123**（与 T23.6 口径一致）。环境备注：本机沙箱下 JUnit `@TempDir` 不可用，临时文件测试落在工程内 `target/`。
  - **本批不做**：T26（chat 族下沉）/ T27（协议层方言化）/ T28（横切策略化 + catalog 按 kind 键化）/ T29+（各 kind 族）——按批次推进，不做一次性大而全重构。

- [x] **T26 chat 族下沉 `net.hegq.mos4j.model.chat`**（2026-11-19）
  - **T26.1 动因**：建设初始不怕破坏——公共契约尚未固化时把 chat 家族一次整理到稳定层级，免得 chat 长期留在根级成为「特例根」，后续每个 kind 族都要跟这个例外搏斗。**行为零变化**（纯搬家）。
  - **T26.2 搬家**：14 类 → `net.hegq.mos4j.model.chat`：`ChatModel` / `Request` / `Response` / `Message` / `Role` / `ContentPart` / `Tool` / `ToolCall` / `Capability` / `StreamChunk` / `StreamEmitter` + chat 专属契约异常 `EmptyResponseException` / `StreamTruncatedException` / `StreamAbortedException`。
  - **T26.3 留在根级（跨 kind 底座）**：`Artifact` / `TaskHandle` / `TaskStatus` / `TaskPoller`；`Usage` / `UsageDetails` / `InputTokenDetails` / `OutputTokenDetails` / `UsageJson`（token 计量，chat 与 embedding 共用，口径 M6 不变）；`StatusError` / `ModelTimeoutException`（宿主 catch 的契约异常，跨 kind 皆适用）。
  - **T26.4 影响面**：消费方 import 全量改写——`mos4j-model` 内 `protocol/*` / `decorate` / `retry` / `catalog`；`mos4j-session`（`Event` / `Projection` / `Transcript` / `Session` / `context/*`）、`mos4j-tool`（`ToolRegistry`）、`mos4j-agent`（`Agent` / `Config` / `ModelCatalog` / `sdk.Mos4j`）、`mos4j-spring-boot-starter`（`Mos4jAutoConfiguration`）。消费方里的全限定名写法一并改写，**0 处遗留**。
  - **T26.5 测试随族走**：三个 L1 语料场景测试下沉到 `net.hegq.mos4j.model.chat`（chat 场景回归）；根包测试只留底座（`ArtifactTest` / `TaskHandleTest` / `UsageJsonTest` / `L1CorpusIntegrityTest` / `SseParserFuzzTest`）。
  - **T26.6 依赖方向**：`chat → 根级`；`protocol/*` → `chat` + 根级；`decorate` / `retry` / `catalog` → `chat`；**根级不依赖 chat**（`BoundaryRulesTest` 绿）。
  - **T26.7 验证**：「mos4j-model」19 类 / **141 用例**；全仓 **972 用例**（core 20 / model 141 / runtime 99（7 跳过）/ tool 359 / session 147 / agent 206），**0 失败 / 0 错误**；`./mvnw verify` 绿。
  - **T26.8 文档**：API.md 新增 §3.19（搬家清单 + 影响面 + 依赖方向）；§3.18 批次计划表标记 T26 已落地；CHANGELOG 新节。
  - **本批不做**：T27（协议层方言化 `protocol.<方言>.<kind>`）/ T28（横切策略化 + catalog 按 kind 键化）/ T29+（各 kind 族）。

- [x] **T27 协议层方言化：`protocol.<方言>.<kind>`**（2026-11-19）
  - **T27.1 动因**：协议层第一维度从「平台」换成「**方言（wire family）**」——兼容性是方言级的（OpenAI 方言一份覆盖 DeepSeek / Kimi / Qwen 兼容模式 / 豆包 / 智谱 / SiliconFlow / OpenRouter / vLLM / Ollama / 百炼兼容模式），按平台分 = 同一套线格式写 10+ 份适配器。包结构现在把「方言 × kind」矩阵立住：**后续加 kind 只加一格，不动已有格子**。
  - **T27.2 包结构**：`protocol/openai/chat/`（`OpenAiChatModel` / `OpenAiConfig` / `OpenAiDtos` / `OpenAiStreamDtos` / `OpenAiStreamRules`）、`protocol/anthropic/chat/`（5 类）、`protocol/gemini/chat/`（4 类）；测试包同步下沉（`OpenAiChatModelTest` / `OpenAiStreamRulesTest` / `AnthropicStreamRulesTest` / `GeminiStreamRulesTest`）。
  - **T27.3 破坏性变更**：包路径 `protocol.<方言>` → `protocol.<方言>.chat`；全仓 import 改写（含 agent / session / tool / starter / examples），**0 处遗留**；**行为零变化**。
  - **T27.4 eucp-ai 消费面**：路径变（`protocol.openai.X` → `protocol.openai.chat.X`，Config / Rules 同理）；**wire 层路径不变**（`wire.SseEventReader` / `wire.StreamTermination`）。
  - **T27.5 保留项（刻意）**：**方言级共享层**（连接配置 / 鉴权 / extra body / 扩展钩子）等第二个 kind 落地时再抽——届时有两个实例才能定形共享面，现在抽就是猜。
  - **T27.6 验证**：「mos4j-model」19 类 / **141 用例**；全仓 **972 用例**（core 20 / model 141 / runtime 99（7 跳过）/ tool 359 / session 147 / agent 206），**0 失败 / 0 错误**；`./mvnw verify` 绿。
  - **本批不做**：方言级共享配置抽取（T27.5）；T28（横切策略化 + catalog 按 kind 键化）；T29+（各 kind 族）。

- [x] **T28 kind 谱系的类型化身 + 目录按 kind 键化**（2026-11-19）
  - **T28.1 动因**：kind 谱系（§3.18）之前只是文字；目录与注册表硬绑 `ChatModel`，宿主无法回答「这一项是什么 kind」。
  - **T28.2 `ModelKind`**（根包）：`CHAT` / `EMBEDDING` / `RERANK` / `IMAGE` / `VIDEO` / `SPEECH` / `ASR` / `FILE` / `REALTIME`；与 `Capability`（chat 协议内部能力位）分工，与方言（怎么说）正交。
  - **T28.3 `ModelOption<T>` 泛型化**：`(ModelKind kind, String id, String label, T model)`；工厂 `ModelOption.chat(id, model)` / `chat(id, label, model)`；校验 kind / ID / 句柄非空，标签空 = 用 ID；旧构造器与 `chat()` 访问器删除（改为 `model()`）。
  - **T28.4 agent `ModelCatalog` 按 kind 校验**：`List<ModelOption<ChatModel>>`；`kind != CHAT` 装配期报错——目录的「下一轮切换」语义只对 chat 成立。消费方：`Agent` / `Config` / `sdk.Mos4j` / `ModelCatalogTest` / `SubAgentFlowTest`。
  - **T28.5 刻意不改（口径入 API §3.21.4）**：装饰器壳仍锁 `ChatModel`（各 kind 调用签名不同、无共同超类型可装饰，硬抽只能靠反射或 `Object`）；`catalog.ModelRegistry` 按 kind 键化推迟到第一个非 chat kind 落地；重试机制本就 kind 无关（分类器注入）。
  - **T28.6 验证**：「mos4j-model」20 类 / **148 用例**（+`ModelOptionTest` 7 条）；`mos4j-agent` **207**（+kind 校验 1 条）；全仓 **980 用例**（core 20 / model 148 / runtime 99（7 跳过）/ tool 359 / session 147 / agent 207），**0 失败 / 0 错误**；`./mvnw verify` 绿。
  - **本批不做**：T29+（各 kind 族：embedding / rerank → 文件 / TTS / ASR → 图像 / 视频 → Realtime）；`ModelRegistry` 按 kind 键化。

- [x] **E9 `examples/model` 跟上模型模块的新能力（装配面）**（2026-11-19）
  - **E9.1 动因**：模型模块已把「调用面之外」的东西攒齐（`retry` / `decorate` / `catalog` / `wire` / `ModelKind` 谱系 / `Artifact` + `TaskHandle`），示例却还停在「直连一个 `ChatModel`」。示例定位是**装配说明书**，装配面缺了等于只教了一半。
  - **E9.2 新增 `ModelSurface`**：装配侧六个真问题各一段可读代码——`registry()`（名字 → 工厂，未知名字 fail-closed 并列出已注册名）、`catalog(...)`（`ModelOption<ChatModel>` 带 kind / label）、`decorate(...)`（观测 → 降级 → 重试 → 超时 → 协议模型，空参数 = 不装那层）、`withCache(...)`（只缓存非流式成功，故**不进**默认链）、`awaitTerminal(...)`（宿主轮询循环，`UNKNOWN` **不算**终态）、`requireArtifact` / `describe` / `promoteToDisk`（产物取用与**由宿主**落盘）。
  - **E9.3 新增 `ScriptedTaskPoller`**：标注「本地替身，不是某个厂商的实现」；脚本用完即抛 `IllegalStateException`（不静默重复最后一步）。
  - **E9.4 `ModelExample` 改造**：`assemble(...)` 改走 `ModelRegistry`（未知协议 fail-closed）；`main` 收尾调 `printAssembly(model)` 打印目录 / 装饰 / 异步 / 产物四段；类注释补「调用面之外还有装配面」。
  - **E9.5 测试**：新增 `ModelSurfaceTest` **13 条**（注册表 / 目录 / 装饰顺序 / 非瞬态不重试 / 降级合能力 / 缓存键 / 轮询终态 / 轮询耗尽 / 失败必带原因 / 产物形态 / 落盘），`examples/model` 6 → **19 条**；examples 侧 32 → **45**（`-Pexamples`）/ 35 → **48**（`-Pexamples,mcp`）。
  - **E9.6 验证**：四套 reactor 复跑——默认 **980 / 0 / 0 / 7**（116 个测试类）、`-Pstarter` **1004**、`-Pexamples` **1025**、`-Pexamples,mcp` **1028**，全绿。
  - **E9.7 环境备注（如实记）**：本机沙箱禁写 `~/.m2`，`dependency:analyze` 本轮**没跑成**（不是「无告警」）；`@TempDir` 同不可用，落盘用例写 `target/model-surface-test/` 并自行清理。
  - **E9.8 文档同步**：`CHANGELOG.md`（新节 + 机械门基线 980/1004/1025/1028 + 基线演进链）、`README.md`、`docs/release.md`、`docs/contract/{MCP-STATUS,REVIEW-SHEET,INVARIANT-TESTS,INVARIANT-TEST-MAP,SELF-INVENTED,GO-DIFF}.md`、`examples/README.md`、`examples/model/README.md`。
  - **本批不做**：非 chat kind 的适配器（embedding / rerank / 图像 / 视频 / TTS / ASR / Realtime）——只有 kind 与公共底座，示例不假装它们能跑。

- [x] **E10 `examples/model` 变循环对话 + 配置收进 Java 常量**（2026-11-19）
  - **E10.1 动因**：纯模型示例只跑「一个问题」，看不出「状态归宿主」到底长什么样（历史怎么攒、失败怎么不退化成半轮）；配置又散在 `ModelExample.PROTOCOL` 与注册表里的字面量，换模型得翻代码找字符串。
  - **E10.2 新增 `ModelConfig`**：配置全部是 Java 常量——协议、三方言的密钥 / 基址 / 模型名、环境变量名（唯一真源）、缺省模型名、系统提示词、超时、循环命令词与提示符。取值顺序：**常量 → 同名环境变量 → 协议缺省**；`provider(protocol, getenv)` 可注入环境变量来源（用例不开真环境）。密钥常量默认留空（写进源码会跟 git / jar / 日志传播）；`Provider.toString()` **给密钥打码**。`ModelSurface.registry()` 的缺省模型名改引 `ModelConfig.DEFAULT_*_MODEL`（去掉字面量副本）。
  - **E10.3 新增 `ModelChatLoop`**（宿主自留历史那半边）：每轮把 `user` + `assistant` 追加进历史、下一次整段带上。三条口径——**失败不进历史**（抛异常就什么都不追加）、**空回答不算一轮**（既无正文也无工具调用时抛错且不追加）、**历史不可变出去**（`history()` 返只读副本）；`reset()` 保留系统提示词。历史不落盘 / 不压缩 / 不裁剪（那是会话层的活）。
  - **E10.4 `ModelExample --loop`**：`/exit`·`/quit`·EOF 退出，`/reset` 清历史，`/history` 报条数与轮数；**单轮失败不带走整个进程**（打印原因 + 根因，继续读下一行）。`runLoop(model, reader, out)` 输入输出都是入参（用例不开真终端）。
  - **E10.5 测试**：新增 `ModelConfigTest` **8 条**（三档取值顺序 / 常量空时用环境变量 / 只剩缺省 / 各方言读各自的环境变量名 / 空白同于未设 / 密钥不外泄 / 未知协议 fail-closed / 装配入口同源）+ `ModelChatLoopTest` **13 条**（逐轮历史 / 副本与轮数 / reset 留提示词 / 空提示词不带 system / 失败不改历史 / 空正文不算一轮 / 空问题直接拒 / 流式也进历史 / 命令词与 EOF / 单轮失败不中断 / 流式增量进注入的流且不重复 / 不支持流式时退回非流式），`examples/model` 19 → **40 条**；examples 侧 45 → **66**（`-Pexamples`）/ 48 → **69**（`-Pexamples,mcp`）。
  - **E10.6 真端点验证**：本地起假 OpenAI 端点（脚本 `HttpServer`）跑 `--loop`，服务端逐轮收到 2 → 4 → 6 条消息（system 只一条、assistant 原样带回）；连不上的端点走「这一轮失败 + 根因 `ConnectException`，历史未改动」。
  - **E10.7 验证**：四套 reactor 复跑——默认 **980 / 0 / 0 / 7**（116 个测试类）、`-Pstarter` **1004**、`-Pexamples` **1046**、`-Pexamples,mcp` **1049**，全绿。
  - **E10.9 循环对话可走流式**：`ModelConfig.STREAM_IN_LOOP`（编译期开关，默认 true）→ `runLoop` 走 `ModelChatLoop.askStream`，增量实时打到**注入的** `PrintStream`；**模型不支持流式时自动退回非流式**，开头一行 `[模式]` 说清是哪种（不静默换挡）。真端点实跑：单轮出字正常、多轮历史照旧累积（5 条 = system + 2×2）；用例先把常量当「可能被填了真值」处理——三档顺序测在 `resolve(...)`、协议↔变量名测在 `envNames(...)`，**宿主改配置不会让用例变红**。
  - **E10.10 收掉 chat 示例里的异步/产物演示（方案 A）**：`TaskHandle` / `TaskStatus` / `TaskPoller` + `Artifact` 服务的是图像 / 视频生成、文档解析这类 kind，chat 是同步的「一次请求换一次响应」，**没有那条生命周期**。在 chat 示例里演假状态转移 + 编造的 4 字节 PNG，恰好违反本示例自己写的「不假装它们能跑」。做法：`ModelSurface` 去掉 `awaitTerminal` / `requireArtifact` / `describe` / `promoteToDisk`（类注释从四件事收为两件）；删 `ScriptedTaskPoller`；`printAssembly` 去掉 `[异步]` / `[产物]` 两段；`ModelSurfaceTest` 13 → 8 条（异步/产物语义由 mos4j-model 的 `TaskHandleTest` 9 条 / `ArtifactTest` 9 条守）。真场景随第一个非 chat kind 落地时单独出模块。验证：`-Pexamples` **1041**、`-Pexamples,mcp` **1044**，全绿。
  - **E10.8 文档同步**：`CHANGELOG.md`（新节 + 机械门基线 + 基线演进链 + 示例集 #10 补一句）、`README.md`、`docs/release.md`、`docs/contract/{MCP-STATUS,REVIEW-SHEET,INVARIANT-TESTS,INVARIANT-TEST-MAP,SELF-INVENTED,GO-DIFF}.md`、`examples/README.md`、`examples/model/README.md`；`docs/mos4j-tasks.md` 追加本条。
  - **本批不做**：历史持久化 / 压缩 / 裁剪（属会话层）；循环里不做默默重试（要重试就在 `decorate` 里显式叠）。

---

## T29 模型族扩展第 2 批：按 kind 逐族落地（2026-11-27 立项；T29.0 + T29.1 已完成于 2026-11-30）

> 动因：`mos4j-model` 至今只有 chat 一个族（`Capability` / `Request` / `Response` / 装饰器全部锁 chat），而
> 宿主最常要的第二族是 **embedding**；T28.5 明确挂了两笔账（`ModelRegistry` 按 kind 键化、装饰器壳的边界）
> 都要等「第一个非 chat kind」来清。同时 `ModelKind` / `Artifact` / `TaskHandle` / `TaskPoller` / `Usage`
> 这些跨 kind 底座已经在了——缺的是契约、方言格与装配面。

**分批口径（不按厂商，按生命周期形状）**：

| 批 | 族 | 形状 | 本批新增的机制 | 风险 |
|---|---|---|---|---|
| **T29.0** | —（跨族前置） | — | `Model` 薄接口、`ModelRegistry<T>` 键化、`defaultModel(kind)`、异常与 `Usage` 跨族复用 | 低（行为零变化） |
| **T29.1** | embedding / rerank | 一次 JSON 同步 | 第一条非 chat 契约 + 方言格 + 装配入口 | 低 |
| **T29.2** | ASR / TTS / 文件解析 | 二进制进 / 二进制出（或 SSE 音频块） | `Source` 输入、`BinaryStreamEmitter`、`HttpTransport` 二进制与 multipart | 中（数据形态） |
| **T29.3** | 图像 / 视频 | 异步：提交 → 轮询 → 取产物 | `TaskPoller` 首个真实现 + `ArtifactSink` 落盘策略 | 高（状态机） |
| **T29.4** | Realtime | WebSocket 双向 | 独立传输 | 高（建议暂缓，先写「不做」边界） |

> 铁律：每批**独立可验证**（四套 reactor 全绿 + 依赖纪律仍是 Jackson / RE2J / JDK）；
> 不把两类风险（数据形态 + 状态机）压在同一批；方言优先——**加 kind 只加一格，不动已有格子**。

### T29.0 跨族前置四笔（行为零变化，先做）

- [x] **T29.0.1 `Model` 薄接口（只放 `provider()`）**
  - 落点：`net.hegq.mos4j.model.Model`（`String provider()`）；`chat.ChatModel extends Model`（缺省实现原样搬上来）；三方言模型 / 装饰器 / `SwitchableChatModel` 的 `provider()` 覆写不变。
  - 口径：`Describe` / `ModelOption` / 注册表 / 目录统一问「跟谁说话」用一个方法；**不放 `capabilities()`**——chat 的能力位是协议内部概念（§3.18.4），搬上去就等于说「embedding 也支持 STREAMING」。
  - 守护：`Model` 上只有 `provider()` 一个方法（反射断言，防日后往里塞第二样东西）；`ChatModel` 的 provider 路由（协议 id / 装饰器透传 / 宿主自带报类名）用例不变。
- [x] **T29.0.2 `ModelRegistry<T>` 键化 + 按 kind 分表**
  - 落点：`catalog.ModelRegistry<T>` + `Factory<T>`（`T create(Map) throws Exception`）；新增 `catalog.ModelRegistries`（或同名 `ModelCatalogs`）持 `Map<ModelKind, ModelRegistry<?>>`，跨表只能拿 `Model`。
  - 口径：**不允许**一个大表 `create → Object`（编译期安全全丢，调用方全靠强转）；`ChatModels.standardRegistry()` 返回 `ModelRegistry<ChatModel>`（源码兼容消费方）。
  - 破坏性：泛型化是源码级改动（`agent` / `sdk.Mos4j` / starter / `examples/model` 少量改写）；`ModelRegistry.create` 签名不变。
  - 守护：未知名字 fail-closed（沿用）+ 跨 kind 名字冲突不互相污染 + `names()` 顺序 + 按 kind 取表取不到即 fail-closed。
- [x] ~~**T29.0.3 `Protocol.defaultModel(ModelKind)`**~~ → **2026-11-30 回退：取消缺省模型名**
  - 原落点：`assembly.Protocol` 的缺省模型名表按 kind 分组（`defaultModel(kind)`；`defaultModel()` = CHAT）。
  - **回退理由**：各家账号上开通了哪些模型，SDK 无从知道——写死一个名字等于赌它「还在、还开通、
    名字没改」，赌输的表现是「跑了半年突然 404」。缺省名是画蛇添足，已拿掉。
  - **现在的口径**：模型名是装配的**必填项**（参数或环境变量），缺了装配期 fail-closed 并点名
    该给什么（`assembly.ModelNames.require`，八个装配入口共用）；`Protocol` 只留变量名，
    `kinds()` 改显式入参（矩阵仍由它派生）；适配器层的 `DEFAULT_MODEL` 一并删除，
    保留 `DEFAULT_BASE_URL` / `DEFAULT_API_VERSION` / `DEFAULT_TIMEOUT`（协议事实，不是账号能力）。
    详见 `docs/contract/API.md` §3.27。
  - 口径（不变）：**装配入口按族分文件**（`ChatModels` / `EmbeddingModels` / …），**不做** `Models.of(kind, …)` 全 kind 巨型 `switch`——各族构造参数不同（如 `ofGemini(cfg, requireFinish)`），统一入口只能退化成返回 `Model` 或上泛型体操。跨层在**口径**上统一，不在签名上统一。
  - 守护：每族一条 fail-closed（`AssemblyTruthTest.missingModelNameFailsClosed` /
    `SpeechAssemblyTest` / `ImageVideoAssemblyTest` / `Mos4jAssemblyTest`），
    报错要点名环境变量（`OPENAI_MODEL`）。
- [x] **T29.0.4 异常与用量跨族复用（真正的统一面）**
  - 口径：全族统一 `StatusError` / `ModelTimeoutException` / `EmptyResponseException`，共享 `RetryPolicies` 分类器（本就 kind 无关，是现成红利）；**`Usage` 直接复用，不造 `XxxUsage`**（embedding 的 `completionTokens = 0`，`freshInput()` / `cacheHitRatio()` 口径照样成立）。
  - 口径：各族的 `*Response` 保持自家类型（只共用 `Usage` 与异常）；`EmptyResponseException` 的「空响应」定义按族各自写清（向量维度为 0 ≠ 文本为空白）。
  - 守护：跨族 `Usage` 口径一致（同一 `UsageJson` 序列化 + `partsSumDelta()` 自检）；各族异常分类落进同一张 `StatusError.statusCodeOf` 表。
  - **T29.0 验收**：`./mvnw verify` 全绿且**用例数只增不减**；`BoundaryRulesTest` 绿（新增 `Model` 在根级，`chat → 根级` 依赖方向不变）；四套 reactor 基线重记（开工前先跑一遍留底，便于逐批对比）。

### T29.1 embedding / rerank（第 1 批：一次 JSON 同步）

> 为什么先它：形状最简单（同步、无流、无异步），能把「契约 + 方言格 + 目录 + 装配 + 守护范式」
> 一次跑对；业务侧最常用；后续三批照抄这套骨架。

- [x] **T29.1.1 `model.embedding` 契约**
  - 落点：`EmbeddingModel`（`EmbeddingResponse embed(EmbeddingRequest request[, CancellationToken])`；不提供流式，不定义 `capabilities()`）；`EmbeddingRequest(List<String> inputs, Integer dimensions, String encodingFormat)`；`EmbeddingResponse(List<float[]> vectors, Usage usage, String model)`。
  - 口径：**`vectors` 与 `inputs` 顺序一一对应**（不用 `Map`——顺序丢了就是静默错配），构造时校验长度相等；`dimensions` 透传（Matryoshka 不在本地截断）；空 / 空白输入 fail-closed（不发请求、不返回空向量）。
- [x] **T29.1.2 `model.rerank` 契约**
  - 落点：`RerankModel`（`rerank(RerankRequest[, ct])`）；`RerankRequest(String query, List<String> documents, Integer topN)`；`RerankResult(int index, double score, String document)` + `RerankResponse(List<RerankResult> results, Usage usage)`。
  - 口径：结果**必带原始下标**（`index`），降序但可 `topN` 截断——宿主必须能把分数映射回自己那个数组。
  - **待定决策（开工前拍板）**：rerank 无 OpenAI 官方口径；事实兼容面是 Cohere 风格 `/rerank`（Jina / vLLM / 百炼均兼容）。建议开 `protocol.cohere.rerank` 方言格，其余平台走该方言 + `Config`；**不建议**塞进 `protocol.openai.rerank`。
- [x] **T29.1.3 方言格与装配**
  - 落点：`protocol/openai/embedding/`（`OpenAiEmbeddingModel` / `OpenAiEmbeddingConfig` / `OpenAiEmbeddingDtos`）；按需 `protocol/anthropic/embedding/`、`protocol/gemini/embedding/`（**先只做一家真验证，其余按宿主需求排**）；`assembly.EmbeddingModels.of(protocol, ProviderConfig)`。
  - 口径：连接配置先复用各族自己的 `*Config`（方言级共享层仍按 T27.5 挂账：等第二个 kind 真落地、有两个实例才抽共享面）。
- [x] **T29.1.4 方言 × kind 支持矩阵（fail-closed）**
  - 落点：矩阵表（哪家方言支持哪个 kind）进 `docs/contract/API.md`，并在 `assembly` 里落一份可断言的常量；未支持组合（如「Gemini × rerank」）**装配期报错并列出支持矩阵**，而不是运行时 404。
- [x] **T29.1.5 守护测试**
  - 出站报文断言（本地假端点）：批量顺序 / `dimensions` / `encodingFormat` / 鉴权头 / 未知字段不丢；维度为 0 的响应 fail-closed；非 2xx → `StatusError`（带状态码，可被 `RetryPolicies` 分类）；rerank 下标映射（乱序返回也能正确对位）；`Usage` 归一口径；矩阵 fail-closed；矩阵表每一格都有用例（表驱动）。
  - 不出网：全部本地假 HTTP 端点（与现有 L1 场景同一套路）。
- [x] **T29.1.6 examples**
  - 新增 `examples/embedding`（E10.10 已约定「真场景随第一个非 chat kind 单独出模块」）：演示批量顺序、维度、rerank 下标映射、失败分类；`examples/pom.xml` 挂模块（八个 → 九个）。
  - **不演异步 / 产物**（那是 T29.3 的族）；`examples/model` 不动。
- **T29.1 验收**：默认 reactor 仍恰为六模块；四套 reactor 全绿并重记基线；`ModelRegistry<ChatModel>` 的消费方 0 处遗留；依赖纪律不变。

### T29.0 + T29.1 落地记录（2026-11-30）

**基线**（四套 reactor，均 `0 失败 / 0 错误`）：默认 **1082 / 0 / 0 / 7**（core 20 / model 237 /
runtime 99（7 跳过）/ tool 359 / session 147 / agent 220）、`-Pstarter` **1106**、
`-Pexamples` **1147**（示例自身 65 条）、`-Pexamples,mcp` **1150**。默认 reactor 仍**恰为六模块**。

**与原计划的三处偏差**（都是「计划落地时形状变了」，不是漏做）：

1. **方言级共享面提前抽了**（T27.5 挂账清掉一半）：计划写「连接配置先复用各族自己的 `*Config`」，
   但第二个 kind 落地后共享面已经定形——真正共通的只有**鉴权 / 基址 / 超时 / 附加头**四样，
   **模型名不共通**（同一条连接上 chat 叫 `gpt-4o-mini`、embedding 叫 `text-embedding-3-small`）。
   于是抽出 `protocol.openai.OpenAiConnection`（模型名不进连接面），`OpenAiConfig` 改为委托它
   （公开签名不变，源码兼容）。**Cohere 方言不复用它**——两家现在都是 `Bearer` 鉴权是巧合，
   共用会让「某家改鉴权方式」牵动另一家。
2. **没有单独的 `OpenAiEmbeddingConfig`**：连接面共用 + 模型名逐实例给，
   适配器签名是 `OpenAiEmbeddingModel(OpenAiConnection, String model)`。
   再造一份 `EmbeddingConfig` 只会把连接面抄第二遍。
3. **`RerankResponse` 的降序改在构造时保证**（原计划写「方言层保证」）：降序是契约的一部分，
   靠约定维持等于赌每个组装方都记得排；构造时排（同分保持原顺序）后，忘了排也不会错。
   方言层仍排序（为了能正确截断 `topN`），但那已经是兵底。

**矩阵真源**：`assembly.ModelSupport`（方言 × kind → 支持与否）。
`Protocol` 枚举仍只收**有 chat 面的方言**（它是 SDK 门面的授权清单）；`cohere` 只有 rerank 面，
只登记在矩阵里（`RerankModels.of(dialectId, …)` 按字符串方言 id 入口）。

**T29.2（ASR / TTS / 文件解析）尚未开工**：本批只做到 T29.1（一次 JSON 同步那一类），
二进制进出与异步状态机按原计划分开走，不与本批的风险叠加。


### T29.2 ASR / TTS / 文件解析（第 2 批：二进制进出）

> 本批的风险不是协议，是**数据形态**：大二进制不能进请求对象，二进制响应不能靠 JSON 信封。

- [x] **T29.2.1 `Source`：二进制输入（与 `Artifact` 对偶）**
  - 落点：`net.hegq.mos4j.model.Source`（sealed：`InMemory(byte[], mediaType)` / `OnPath(Path, mediaType)` / `OnUrl(URI, mediaType)`）。
  - 口径：**框架不读宿主文件系统**——`OnPath` 只是宿主显式递进来的引用（沙箱与写前观察门在 `mos4j-tool` 上层）；音频 / 视频 / PDF **禁止走 base64 塞进 `ContentPart`**（内存翻倍 + 审计想序列化它）。
  - 落地补记：`InMemory` 构造即拷贝（防御性）；`toString` 只报类型与长度（不进日志）；空内容 fail-closed。
- [x] **T29.2.2 二进制流与传输层扩展**
  - 落点：`BinaryStreamEmitter`（`emit(byte[] chunk)`，不复用 `StreamChunk`——它是 `String delta`）；`transport.HttpTransport` 增 `sendBinary` / `sendMultipart`（鉴权头、超时、取消三件事**只在这一层实现一次**）。
  - 口径：**不引入音频编解码**（不拉 ffmpeg / JNI），只透传字节；采样率与格式由 `Config` 与调用方决定。
  - 落地补记：`transport.MultipartBody` / `MultipartPart` 负责拼 multipart（文件名清洗：不带路径分隔符与控制字符）；`HttpResponseBody` 增 `headers`（有的协议把轮询地址放在响应头里），旧两参构造保留。
- [x] **T29.2.3 三族契约**
  - `SpeechModel.synthesize(SpeechRequest) → Artifact`（TTS：产物一律 `Artifact.InMemory`，落盘归宿主）；`TranscribeModel.transcribe(Source[, ct]) → Transcript(String text, Usage usage, List<Segment> segments)`（ASR）；`FileModel.parse(Source) → ParsedDocument(List<Block> blocks, Usage)`（文件解析）。
  - 口径：TTS 的 SSE 音频块（`audio.delta` 那类）走 `BinaryStreamEmitter`；文件解析若为异步（部分厂商）**不在本批**（等 T29.3 的 `TaskPoller`）。
  - **落地偏差（重要）**：文件解析**改成了异步**——`FileModel.submit(Source)` / `refresh(FileHandle)`，
    没有同步的 `parse`。真实协议几乎都是「提交 → 排队 → 解析 → 取结果」（大 PDF 要几十秒到几分钟），
    做成同步调用等于在框架里塞一个隐式轮询循环；而「等多久」「查不动了怎么办」是宿主该决定的事。
    **连带**：另立 `FileHandle`（不套用 `TaskHandle`——后者装的是二进制产物，
    解析结果是结构化文本，塞进 `Artifact` 就等于拍平成 JSON 字节）。
    `ParsedDocument` / `Block(type, text, page)` 保持原计划（**块保留页码**；没给页码时为 `null`）。
- [x] **T29.2.4 守护测试**：multipart 报文断言（边界 / 头 / 文件名 / `Content-Type`）；二进制响应体直通（非 JSON 信封）；中途取消（`CancellationToken` 中断在途上传 / 下载）；`Source` 三形态各自路径；大对象不进日志（长度 + 类型，不回显字节）；空输入 fail-closed。
  - 落地补记：文件解析另加四条守护——**`Operation-Location` 缺失即当场报错**（不给查不了的句柄）、未知状态落到 `UNKNOWN`、失败必带原因、密钥不进 `toString`。
- [x] **T29.2.5 examples**：`examples/speech`（TTS 出 `Artifact` + 宿主落盘演示；ASR 用本地假端点回放；文件解析演示宿主自己的轮询循环）。

### T29.3 图像 / 视频（第 3 批：异步任务）

> 本批是**状态机**风险：第一个真 `TaskPoller` 实现，且「产物落在哪、谁清理」必须由宿主决定。

- [x] **T29.3.1 契约**：`ImageModel.submit(ImageRequest[, ct]) → TaskHandle`、`VideoModel.submit(VideoRequest[, ct]) → TaskHandle`；轮询用现有 `TaskPoller`（口径不变：只「刷新一次」，退避与超时归宿主）。
  - 落地补记：`ImageModel` / `VideoModel` **直接 `extends TaskPoller`**——提交与刷新是同一个对象的两个动作（任务号与查询端点同源）。
- [x] **T29.3.2 进度不破签名**：`TaskPoller` 增缺省方法 `default TaskUpdate refreshDetailed(TaskHandle handle) { return TaskUpdate.of(refresh(handle)); }`（`TaskUpdate(TaskHandle handle, Integer progressPercent)`）；`TaskHandle` / `TaskStatus` **不改**。
- [x] **T29.3.3 可选轮询工具（不夺权）**：`TaskWatcher.poll(poller, handle, PollingPolicy, CancellationToken)`——把「退避 / 总超时 / `UNKNOWN` 不算终态 / 终态必带原因」四条每家都会重写一遍的逻辑收成工具；**默认不装**，宿主显式调用。
  - 落地补记：**总超时抛 `ModelTimeoutException`**（不返回 `FAILED` 句柄——「没等到」与「服务端说失败了」是两件事）；**取消抛 `CancellationException`**（`CANCELED` ≠ 失败）。
- [x] **T29.3.4 产物落盘策略（本批最关键的决策）**：`ArtifactSink` SPI（宿主提供 `Artifact store(Artifact)` → 返回 `Artifact.OnDisk`）；框架只产 `InMemory`，**不替宿主写盘**（沿用 T25.3 口径⑦）。不做 SPI 的代价已在 E10.10 付过：示例只能编假 PNG。
  - 落地补记：**框架不替宿主下载 URL**——百炼适配器提供「下载产物 URL → 内存产物」的动作，落盘仍由宿主执行。
- [x] **T29.3.5 取消**：长时任务要能放弃——`CancellationToken` 触发时既停本地轮询，也尽力取消远端任务；取消后不得把任务报成 `FAILED`（`CANCELED` ≠ 失败）。
  - 落地补记：框架侧只保证**本地轮询可中断**（`TaskWatcher` 的退避睡眠分片检查令牌）；**尽力取消远端任务**要看厂商有没有取消端点——没有就不假装有。
- [x] **T29.3.6 守护测试**：状态机（`UNKNOWN` 不算终态 / 终态必带原因 / 成功不带原因）；轮询耗尽与总超时；取消不误判为失败；产物形态（内存 vs 落盘）；落盘策略被调用且返回值被采用；进度缺省（不实现 `refreshDetailed` 时进度为 null 而非 0）。
- [x] **T29.3.7 examples**：`examples/image`（真异步流程 + 宿主 `ArtifactSink` 落盘到 `target/`；**不再编造 PNG**）。
  - 落地偏差：模块名落成 **`examples/media`**（图像与视频共享同一套异步任务与产物落盘口径，放一个模块更整齐）。

### T29.4 Realtime（第 4 批：原写「建议暂缓」，本批做掉）

- [x] **T29.4.1 先写「不做」的边界**：`Realtime` 独立传输（WebSocket），**不**塞进 chat 的 `Request`/`Response`（它没有「一次请求一次响应」的形状）；显式声明不参与重试与缓存。
  - 落地补记：**帧与事件分层**——`RealtimeFrame`（文本帧 / 二进制帧）是传输事实，`RealtimeEvent` 是语义事实；**传输 SPI 可替换**（`RealtimeTransport`，缺省 `JdkWebSocketTransport`）；未知事件以 `RealtimeEvent.Raw` 原样透传。
- [x] **T29.4.2 触发条件**：出现真实宿主需求才开工（半成品会以「偶发无响应」的形式长在宿主里）。最小面草案：`sendAudio(bytes)` / `onTextDelta` / `onAudioDelta` / `close`，双向流的背压与音频缓冲策略归宿主。
  - 落地补记：面比草案略宽但同形——`send(RealtimeEvent)` / `receive(timeout)` / `isOpen` / `close`；
    **`receive` 超时返回 `null`**（不是异常）；**背压与缓冲归宿主**（框架不排队音频块）。
    方言格：`openai` → `REALTIME`（`wss://api.openai.com/v1/realtime?model=…`，缺省模型 `gpt-realtime`）。

### T29.2 + T29.3 + T29.4 落地记录（2026-11-30）

**基线**（四套 reactor，均 `0 失败 / 0 错误`）：默认 **1169 / 0 / 0 / 7**
（core 20 / model **324** / runtime 99（7 跳过）/ tool 359 / session 147 / agent 220）、
`-Pstarter` **1193**、`-Pexamples` **1248**（示例自身 **79** 条）、`-Pexamples,mcp` **1251**。
默认 reactor 仍**恰为六模块**；依赖纪律不变（Jackson / RE2J / JDK）。

**与原计划的三处偏差**（都是「计划落地时形状变了」，不是漏做）：

1. **文件解析从同步改成异步**（T29.2.3）：原计划写 `FileModel.parse(Source) → ParsedDocument`。
   真实协议几乎都是「提交 → 排队 → 解析 → 取结果」；做成同步调用等于在框架里塞一个隐式轮询循环。
   改为 `submit` / `refresh`，等多久归宿主。
   **连带**：另立 `FileHandle`（`TaskHandle` 装的是二进制产物，解析结果是结构化文本——
   塞进 `Artifact` 就等于拍平成 JSON 字节，恰好丢掉这一族承诺保留的结构）。
2. **首个文件解析方言选了 Azure 文档智能**（`azure-doc`）：它的报文形状与百炼的异步线格式不同
   （轮询地址在**响应头** `Operation-Location` 里，不在 body 里），
   两者各写一份适配器，不合并。
3. **`examples/image` 落成 `examples/media`**（T29.3.7）：图像与视频共享同一套异步任务与
   产物落盘口径，放一个模块更整齐。

**矩阵真源**（`assembly.ModelSupport`，未支持组合装配期 fail-closed 并列出整张矩阵）：

| 方言 | chat | 嵌入 | 重排序 | 语音合成 | 语音识别 | 图像 | 视频 | 文件解析 | 实时 |
|---|---|---|---|---|---|---|---|---|---|
| `openai` | ✅ | ✅ | — | ✅ | ✅ | — | — | — | ✅ |
| `anthropic` | ✅ | — | — | — | — | — | — | — | — |
| `gemini` | ✅（Interactions） | — | — | — | — | — | — | — | — |
| `gemini-generatecontent` | ✅（旧线格式） | — | — | — | — | — | — | — | — |
| `cohere` | — | — | ✅ | — | — | — | — | — | — |
| `dashscope` | — | — | — | — | — | ✅ | ✅ | — | — |
| `azure-doc` | — | — | — | — | — | — | — | ✅ | — |

**协议测试只碰本地假服务**：HTTP 假端点（`FakeModelServer`，含响应头支持）+
**手写 WebSocket 假服务端**（真实握手、掩码、分片——JDK 只有客户端，不引第三方库）。

### T29 全局不做

- **自动 kind 探测**（靠模型 ID 猜是 chat 还是 embedding）——猜错就是把文本送进图像接口；kind 一律由宿主显式给出。
- **`AnyModel` + `Object result` 的统一接口**——类型安全没了，所有调用方都是强转。
- **在非 chat 族上自动装装饰器**（缓存 / 降级 / 超时）——序列化 key、能力并集、语义都不同，必须显式。
- **方言 × kind 全组合开适配器**——需要哪格开哪格，其余 fail-closed 并列出矩阵。
- **音频 / 视频编解码依赖**（ffmpeg / JNI）；**不读宿主文件系统**（一切外部路径由宿主显式递入）。
- **跨语言对拍**（B25）仍归人做，不在本批。

### T29 验收口径（每批都要重记）

- 四套 reactor 全绿：默认 / `-Pstarter` / `-Pexamples` / `-Pexamples,mcp`，用例数只增不减，基线数字逐批写回本节与 CHANGELOG。
- 默认 reactor 仍**恰为六个模块**（新增示例只在 `-Pexamples` 里出现）。
- 依赖纪律不变：SDK 运行时仍只有 Jackson / RE2J / JDK（MCP 的例外范围不扩大）。
- 文档：`docs/contract/API.md` 新增对应小节（契约 + 方言格 + 矩阵 + 分层口径）、`CHANGELOG.md` 新节、各示例 README、`docs/release.md` 基线。

### T30 Gemini 主线切到 Interactions（2026-11-30 已落地）

- **T30.1 动因**：Google 当前主线是 **Interactions**（`POST {base}/interactions`，类型化 `steps[]`，
  以 `interaction.completed` 事件收尾）；旧线格式（`candidates[]` + `finishReason`）仍在存量网关里跑。
  两套线格式塞进一个适配器只能靠 `if`，因此按 **wire family（包名即方言）** 分开：
  `protocol.gemini`（Interactions）/ `protocol.gemini.generatecontent`（旧线格式）。
- **T30.2 破坏性变更（已拍板）**：公开协议 id 换位——`gemini` = Interactions，`gemini-generatecontent` = 旧协议；
  `Protocol` 四值，环境变量名由 `name()` 派生（旧方言为 `GEMINI_GENERATE_CONTENT_*`）。
- **T30.3 旧方言一字不改**：迁移只动落点 / 类名 / `PROVIDER` / 错误前缀（`candidates[0]` 取值、`finishReason` 终止判定、
  `require_finish` 逃生阀、EOF 后读 usage 全部原样）；旧用例与语料 `git mv` 到 `gemini/generatecontent` 与
  `model/gemini-generatecontent/`，**断言零修改**。
- **T30.4 Interactions 契约**：模型名在 body（路径固定 `/interactions`）、`x-goog-api-key` + `api-revision: 2026-05-20`、
  系统提示顶层 `system_instruction`、工具历史 `function_call` / `function_result` 步骤、
  结构化输出顶层 `response_format {type:"text", mime_type, schema}`、空 `generation_config` 不下发；
  缺省基址走 GA `/v1`（beta 面由宿主显式传 `/v1beta`）。
- **T30.5 流完整性**：`interaction.completed` / `interaction.cancelled` / `error` 任一即完整；`isFinal()` 恒 false
  （读到 EOF，尾随 usage 不丢）；无显式终止事件 = 截断（`i3` 语料）。
- **T30.6 逃生阀只在旧方言入口**：`ofGeminiGenerateContent(config, requireFinish)`；`requireFinish` 不出现在 `ofGemini` 上，
  门面把开关给错协议或宿主自带模型时 **fail-fast**（文案点名旧协议）。
- **T30.7 测试**：新增 `GeminiInteractionsStreamRulesTest`（6）+ `L1GeminiInteractionsScenariosTest`（17，语料 `i1`/`i2`/`i3`）；
  旧套改名后仍是 `GeminiGenerateContentStreamRulesTest`（3）+ `L1GeminiGenerateContentScenariosTest`（16）；
  `ModelSupportTest` / `Mos4jProtocolKnobsTest` / `Mos4jAssemblyTest` / `examples/model` 跟着四方言改口径。
- **T30.8 验证**：四套 reactor 全绿——默认 **1191 / 0 / 0 / 7**、`-Pstarter` **1216**、`-Pexamples` **1270**、
  `-Pexamples,mcp` **1273**。本工作区 `./mvnw` 不可用（wrapper 属性被删），一律用系统 `mvn -o -B`。
- **本批不做**：不接 Interactions 的 beta 面（Managed Agents / Decisions）、不删旧方言（存量网关在用）、
  不动发布配置。
