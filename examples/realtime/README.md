# realtime —— 实时双向示例

**常开通道**那一族的示例：Realtime（WebSocket 双向）。

## 这个示例讲什么

Realtime 没有「一次请求一次响应」的形状——它是一条**常开的双向通道**。所以它不塞进 chat 的
`Request` / `Response`，而是独立一族：

| 族 | 契约 | 关键语义 |
| --- | --- | --- |
| 实时 | `RealtimeModel.open(RealtimeOptions)` → `RealtimeSession` | `send` / `receive` / `close`；**没有**重试与缓存 |

四件宿主必须知道的事，示例都演示了：

1. **会话是常开的**：`RealtimeSession` 有 `send` / `receive` / `close`，没有「一次请求一次响应」。
2. **不装装饰器**：重发一半的对话比失败更糟——Realtime 会话上**不装**重试 / 降级 / 超时。
3. **超时是正常情况**：`receive(timeout)` 返回 `null` 表示这段时间没消息，不是异常。
4. **不认识的事件不丢**：服务端发来没见过的事件，原样以 `RealtimeEvent.Raw` 交给宿主。

还有一层：**帧与事件不是一回事**。帧是传输事实（文本帧 / 二进制帧 / ping），
事件是语义事实（文本输出 / 音频增量 / 错误）。两者分层，传输层可由宿主替换
（`RealtimeTransport` 是 SPI）——示例的用例就是这么跑的：宿主自带一个回环传输，
不碰网络。

## 方言格

| 方言 | chat | 实时 |
| --- | --- | --- |
| `openai` | ✅ | ✅（`wss://api.openai.com/v1/realtime?model=…`） |

## 怎么跑

```bash
export OPENAI_API_KEY=sk-...
export OPENAI_REALTIME_MODEL=gpt-realtime   # 可省略，走协议缺省

# 用例（不碰网络）：宿主自带回环传输，把服务端消息回放一遍
./mvnw -Pexamples -pl examples/realtime -am test

# 真跑：连上去说一句话
./mvnw -Pexamples -pl examples/realtime -am package
java -cp "examples/realtime/target/classes:$(cat cp.txt)" \
     net.hegq.mos4j.examples.realtime.RealtimeExample
```

`cp.txt` 是运行期 classpath（`mos4j-model` 及其传递依赖），示例不自带打包脚本，
最省事的是用 `mvn dependency:build-classpath` 生成。

换基址：`OPENAI_REALTIME_BASE_URL`（本地网关 / 代理）。

## 想看就把配置改这里（`RealtimeConfig`）

| 常量 | 作用 |
| --- | --- |
| `realtime()` | 连接三件套（密钥 / 端点 / 模型名） |

## 一条纪律

**背压与缓冲策略归宿主**：框架不排队音频块（`send` 之后由传输层尽力而为）。
宿主要是有自己的音频管线，就自己在 `send` 之前做节流。
