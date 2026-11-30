# embedding —— 嵌入与重排序示例

第一个**非 chat 族**的示例：嵌入（embedding）与重排序（rerank）。

## 这个示例讲什么

chat 之外的族，契约形状完全不同：嵌入是「一批文本进、一批向量出」，重排序是
「查询 + 候选进、分数出」。SDK 不给它们套同一个壳，而是各给各的契约：

| 族 | 契约 | 关键语义 |
| --- | --- | --- |
| 嵌入 | `EmbeddingModel.embed(EmbeddingRequest)` → `EmbeddingResponse` | 第 i 个向量就是第 i 段文本的；`dimensions` 透传不本地截断 |
| 重排序 | `RerankModel.rerank(RerankRequest)` → `RerankResponse` | 结果必带**原始下标**；降序是契约 |

三件宿主必须知道的事，示例都演示了：

1. **批量顺序即语义**：向量本身看不出对错，错配是静默的。服务端乱序返回时框架按
   `index` 归位——示例直接按顺序取（第 i 个就是第 i 段文本的）。
2. **维度透传**：`dimensions` 原样发给服务端（Matryoshka 截断在服务端做）。
   本地截断等于改了模型语义——前 k 维不是「小模型」，是别的东西。
3. **下标映射**：重排序的结果带原始下标，宿主把分数贴回自己的候选数组
   （`EmbeddingExample.scoresByOriginalIndex`）。没有下标就只能按文本反查——
   同一段文本出现两次就错。

**失败要分类**：429 / 5xx / 空响应值得重试，4xx 重试只是白花配额
（`EmbeddingExample.classify`）。

## 方言格

| 方言 | chat | 嵌入 | 重排序 |
| --- | --- | --- | --- |
| `openai` | ✅ | ✅（`/embeddings`） | — |
| `anthropic` | ✅ | — | — |
| `gemini` | ✅ | — | — |
| `cohere` | —（没有 chat 面） | — | ✅（`/rerank`） |

`cohere` 不在 `Protocol` 枚举里：那个枚举是「有 chat 面的方言」清单（SDK 门面按它装
chat 模型）。只有重排序面的方言登记在支持矩阵里（`ModelSupport`）。
未支持的组合**装配期就报错**并打出整张矩阵——不是运行时 404。

## 怎么跑

```bash
export OPENAI_API_KEY=sk-...              # 嵌入（OpenAI 兼容：/embeddings）
export OPENAI_EMBEDDING_MODEL=text-embedding-3-small   # 可省略，走协议缺省

export COHERE_API_KEY=...                 # 重排序（Cohere 风格：/rerank）
export COHERE_RERANK_MODEL=rerank-v3.5    # 可省略，交给服务端缺省

# 用例（不碰网络）：替身模型真跑一遍宿主那几步
./mvnw -Pexamples -pl examples/embedding -am test

# 真跑：一遍走完嵌入 + 重排
./mvnw -Pexamples -pl examples/embedding -am package
java -cp "examples/embedding/target/classes:$(cat cp.txt)" \
     net.hegq.mos4j.examples.embedding.EmbeddingExample
```

`cp.txt` 是运行期 classpath（`mos4j-model` 及其传递依赖），示例不自带打包脚本，
最省事的是用 `mvn dependency:build-classpath` 生成。

换基址：`OPENAI_BASE_URL` / `COHERE_BASE_URL`（本地 vLLM / TEI / Jina 这类兼容端点）。

## 想看就把配置改这里（`EmbeddingConfig`）

所有可调项都是 `public static final` 常量，改完重编译就生效：

| 常量 | 作用 |
| --- | --- |
| `EMBEDDING_DIALECT` / `RERANK_DIALECT` | 用哪个方言装配 |
| `EMBEDDING_API_KEY` / `EMBEDDING_BASE_URL` / `EMBEDDING_MODEL` | 嵌入的连接三件套 |
| `RERANK_API_KEY` / `RERANK_BASE_URL` / `RERANK_MODEL` | 重排序的连接三件套 |
| `TEXTS` | 要嵌入的文本批次 |
| `QUERY` / `CANDIDATES` / `TOP_N` | 重排序的查询、候选与截断条数 |

## 一条纪律

**装饰器不自动装**：嵌入与重排序不会自动带上重试 / 超时 / 缓存——各族的序列化 key、
能力并集、语义都不同，要就显式加（chat 那边是 `decorate`）。
