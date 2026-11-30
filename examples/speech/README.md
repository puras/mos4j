# speech —— 语音与文档示例

**字节进、字节出**那一族的示例：语音合成（TTS）、语音识别（ASR）、文件解析（FILE）。

## 这个示例讲什么

chat 之外的族，形状不一样。这一族的共同点是**请求或响应里带字节**：

| 族 | 契约 | 关键语义 |
| --- | --- | --- |
| 语音合成 | `SpeechModel.synthesize(SpeechRequest)` → `Artifact` | 产物一律在内存；**落盘归宿主** |
| 语音识别 | `TranscribeModel.transcribe(Source)` → `Transcript` | 上传走 multipart，**字节原样传**；没有时间戳就不编 |
| 文件解析 | `FileModel.submit(Source)` / `refresh(FileHandle)` | **异步**：只给「提交」与「刷新一次」，等多久归宿主 |

三件宿主必须知道的事，示例都演示了：

1. **产物在内存，落盘是宿主的决定**：框架只给 `Artifact.InMemory`；写不写、写哪、叫什么名字
   都是宿主的事（`SpeechExample.saveArtifact`）。框架不替宿主写文件。
2. **框架不读宿主的文件系统，也不替宿主下载**：`Source` 有三种形态
   （`InMemory` / `OnPath` / `OnUrl`），`OnPath` 只是宿主显式递进来的引用。
3. **文件解析是异步的**：`FileModel` 不提供同步的 `parse`，因为真实的文档解析协议都是
   「提交 → 排队 → 解析 → 取结果」。示例里的 `SpeechExample.awaitTerminal` 就是宿主自己的
   轮询循环——退避、总超时、要不要放弃，都是宿主的事。

## 方言格

| 方言 | chat | 语音合成 | 语音识别 | 文件解析 |
| --- | --- | --- | --- | --- |
| `openai` | ✅ | ✅（`/audio/speech`） | ✅（`/audio/transcriptions`） | — |
| `azure-doc` | —（没有 chat 面） | — | — | ✅（`documents:analyze`） |

`azure-doc` 不在 `Protocol` 枚举里（那个枚举是「有 chat 面的方言」清单），登记在支持矩阵里
（`ModelSupport`）。未支持的组合**装配期就报错**并打出整张矩阵。

## 怎么跑

```bash
export OPENAI_API_KEY=sk-...            # 语音合成 / 语音识别
export OPENAI_TTS_MODEL=tts-1           # 可省略，走协议缺省
export OPENAI_ASR_MODEL=whisper-1       # 可省略，走协议缺省

export AZURE_DOCUMENT_KEY=...           # 文件解析（订阅密钥）
export AZURE_DOCUMENT_ENDPOINT=https://xxx.cognitiveservices.azure.com

# 用例（不碰网络）：替身模型真跑一遍宿主那几步
./mvnw -Pexamples -pl examples/speech -am test

# 真跑：一遍走完合成 → 落盘 → 转写 → 解析
./mvnw -Pexamples -pl examples/speech -am package
java -cp "examples/speech/target/classes:$(cat cp.txt)" \
     net.hegq.mos4j.examples.speech.SpeechExample
```

`cp.txt` 是运行期 classpath（`mos4j-model` 及其传递依赖），示例不自带打包脚本，
最省事的是用 `mvn dependency:build-classpath` 生成。

换基址：`OPENAI_BASE_URL`（本地兼容端点）。

## 想看就把配置改这里（`SpeechConfig`）

| 常量 | 作用 |
| --- | --- |
| `TEXT` / `VOICE` / `FORMAT` | 合成文本、音色、音频格式 |
| `speech()` / `transcribe()` / `document()` | 三族各自的连接三件套 |
| `outputDir()` | 产物目录（宿主自己的地盘） |

## 一条纪律

**装饰器不自动装**：语音与文档不会自动带上重试 / 超时 / 缓存——各族语义不同，要就显式加。
Realtime 更是**明确不装**（重发一半的会话比失败更糟）。
