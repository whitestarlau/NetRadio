# 本地 ASR 实时字幕：技术栈调研与接入方案

> 目标：给 NetRadio 加"边听边出字幕"，**纯本地**（不上传音频）、**中文 + 英文混说**、**只考虑旗舰机**。
> 本文基于仓库现状（Kotlin 2.2.21 / Compose MP 1.9.3 / Media3 1.8.0 / iOS 15.0 起）与 2026-12 的生态状态写成。

---

## 0. 结论先行

| 位置 | 推荐技术栈 | 理由 |
| --- | --- | --- |
| **听音识别引擎** | **sherpa-onnx**（Apache-2.0）+ **X-ASR-zh-en 流式 zipformer**（0.16B，int8 **134 MB**，480 ms 分块，自带标点/大小写） | 唯一同时满足：真流式（出部分结果）、中英混说单一模型、自带标点、Apache-2.0、手机 CPU 可跑、三端同一份 ONNX 模型 |
| **Android 取流** | ExoPlayer 自定义 `AudioProcessor` 做 **PCM tee**（旁路复制）→ 重采样 16 kHz 单声道 | 不动播放链路、无需录音权限、无需 MediaProjection、解码一次不重复耗流量 |
| **桌面取流** | 现有 FFmpeg PCM 泵里顺手复制一份 | 已经有 16-bit PCM 在手，成本最低 |
| **iOS 取流** | **AVPlayer 拿不到 PCM**（系统不提供进程内音频 tap）→ 只能：① 第二路 HTTP 连接自己解码（P1，几百行，不动播放器）；② 用 `AVAudioEngine` 重写播放（P2，音画严格同步） | 这是整个需求里最贵的一块，见 §3.3 |
| **iOS 识别** | P1：Apple `SFSpeechRecognizer`（`requiresOnDeviceRecognition = true`，iOS 15+，可在 Kotlin/Native 直调）；P1.5：iOS 26 `SpeechTranscriber`（流式部分结果，效果最好，需 ~150 行 Swift 胶水）；P2：把 X-ASR 搬到 iOS 与 Android 统一 | Apple 自带模型零体积、中文质量高；缺点是不擅长中英混说、单次时长有限 |
| **明确不选** | Android `SpeechRecognizer`、Vosk、Moonshine、Whisper 当主引擎、Qwen3-ASR 当实时引擎、云端 ASR | 见 §2.3 |

工作量粗估（单人）：**桌面 2–3 天 → Android 3–4 天 → iOS 5–8 天**，之后打磨（音乐段门控、模型管理）3 天。
建议顺序反过来做：**先桌面跑通验证"这个模型在广播上到底什么水平"，再决定要不要为 iOS 付重写播放器的代价。**

---

## 1. 这个场景到底难在哪

不是"接个语音识别 SDK"那么简单，五个约束把大部分方案直接排除：

| 约束 | 具体表现 | 对选型的影响 |
| --- | --- | --- |
| **输入是直播流** | 无时间轴、无分段、声明不了时长；存在 HLS / MP3 / AAC / OGG / OPUS 多种封装 | 需要"流式解码 + 流式识别"，不能只吃 wav 文件 |
| **内容是"广播"** | 口播 + 大量音乐 + 广告 + 报时 + 台标 jingle，音乐常常带人声 | 非语音段必须能识别为"没内容"而不是硬翻出字来 |
| **中英混说** | "这个词叫 API"、"昨天是 Monday，今天是礼拜二" | 单一双语模型 > 两个单语模型切语言 |
| **延迟** | 字幕落后音频 > 2 s 就难受；< 1 s 最好 | 必须"边说边出部分结果"，不能整段识别完再出 |
| **旗舰机预算** | 允许 2–3 线程、~10–15% 单核、300–500 MB 常驻内存、模型按需下载 | 0.1–0.3B 参数量级是甜点；≥1B 或 LLM 式解码都不现实 |

还有一个隐性约束：**麦克风拿不到应用音频**。`AudioRecord` / `AVAudioEngine` 的 microphone tap 都只能录麦克风，录不到"本 App 正在播放的声音"。所以必须自己在解码后旁路一份 PCM——这是三端方案分化最严重的地方。

---

## 2. 可用的技术栈全景

### 2.1 引擎横向对比

| 引擎 / 模型 | 许可 | 中英 | 流式 | 标点 | 体积(int8) | 手机可行性 | 评价 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| **sherpa-onnx + X-ASR-zh-en** | Apache-2.0 | 混说 | ✅ 真流式（160/480/960/1920 ms） | ✅ 自带 | 134 MB | ★★★★★ | **首选**，见 §2.2 |
| sherpa-onnx + SenseVoice-Small | 模型许可非 Apache（FunASR） | zh/en/ja/ko/yue | ❌ 非流式（需 VAD 切段） | ✅ 自带 | 163 MB | ★★★★☆ | 精度略逊 X-ASR，但带情感/事件标签、极快；适合"每 2 s 切一段"的懒人方案 |
| sherpa-onnx + Paraformer 流式 | Apache-2.0 | 中英 | ✅ | ❌ 无 | 237 MB | ★★★★☆ | 中文强，中英混说与口语化弱于 X-ASR |
| sherpa-onnx + Whisper（ONNX） | MIT | 多语 | ⚠️ 模拟流式（按 VAD 切段） | ✅ | small 375 MB / turbo ~1 GB | ★★☆☆☆ | 体积大、延迟高、音乐段幻觉 |
| whisper.cpp | MIT | 多语 | ⚠️ 同上（`stream` 示例是 VAD 切段） | ✅ | small q5 ~190 MB | ★★★☆☆ | C/C++ 三端都能编（Android JNI 示例、iOS 有 `build-xcframework.sh`、桌面有 `whisper-jni`），但中文小模型一般 |
| WhisperKit（Swift/CoreML） | MIT | 多语 | ✅ `AudioStreamTranscriber` | ✅ | 626 MB（large-v3-turbo 压缩版，ANE） | ★★★★☆（仅 iOS） | iOS 上开发体验最好；模型从 HF 拉，国内需换镜像/自托管 |
| **Apple Speech**：`SFSpeechRecognizer` / iOS 26 `SpeechTranscriber` | 系统 API | 单语偏强，混说弱 | ✅（Analyzer 有 volatile 部分结果） | ✅ | 0 | ★★★★★（仅 iOS） | 零体积、零依赖、质量高；限制见 §2.4 |
| Vosk | Apache-2.0 | 分语种模型 | ✅ | ❌ | zh 42 MB / en 40 MB | ★★★☆☆ | 2022 年之后基本停更，精度与体验明显落后 |
| Moonshine | MIT | 仅英文 | ✅ | 部分 | 小 | ★★★☆☆ | 与本需求语言不符 |
| FireRedASR / FunASR-Nano | 学术/自定义 | zh/en | ❌ | ✅ | 数百 MB | ★★☆☆☆ | 精度好但非流式、体积大 |
| Qwen3-ASR 0.6B / 1.7B | Apache-2.0 | 多语，榜上最强 | ❌（LLM 式整段解码） | ✅ | 0.6B ≈ 600 MB+ | ★☆☆☆☆ | 手机实时字幕不现实；可留给"离线精修/导出 SRT" |
| Android `SpeechRecognizer` | 系统 | — | — | — | 0 | ✗ | **只能吃麦克风**，无法识别应用内音频；且依赖 Google App，不算"可控本地" |
| 任意云端 ASR | — | — | ✅ | ✅ | 0 | ✗ | 违背"本地"，且电台直播 24 h 流量/费用不可行 |

### 2.2 为什么 X-ASR 最贴合这个 App

X-ASR（SJTU / SII / 复旦 / 华科，2026-06 发布）是 icefall 上的**离线-流式统一 zipformer transducer**，0.16B 参数：

- **单一模型处理中英混说**，不需要选语言、不需要按句检测语言再切模型——这对"中文电台里蹦英文品牌名"是决定性优势。
- **真流式**，官方给了 4 档分块：160 / 480 / 960 / 1920 ms。字幕取 **480 ms** 最平衡（延迟 < 1 s，精度接近离线）。
- **自带标点与大小写**（`-punct` 版本），不用另接标点模型，字幕观感立刻可用。
- **离线/流式同一套权重**：官方基准里 GigaSpeech 流式 480 ms = 9.70，离线 = 9.17；WenetSpeech meeting 9.11 vs 7.06。**差距很小，说明不需要做"流式出草稿 + 离线再精修"的两遍架构**，省一半算力。
- **Apache-2.0**，代码与权重都能商用。
- 官方直接提供 **sherpa-onnx 导出**，Android / 桌面 / iOS 用同一份 ONNX 文件，三端行为一致。

官方自报（greedy，越低越好）：

| 模式 | 分块 | LibriSpeech clean | LibriSpeech other | GigaSpeech | WenetSpeech net | WenetSpeech meeting |
| --- | --- | --- | --- | --- | --- | --- |
| 流式 | 160 ms | 3.49 | 8.75 | 10.32 | 8.72 | 10.47 |
| 流式 | 480 ms | 2.99 | 7.36 | 9.70 | 7.46 | 9.11 |
| 流式 | 960 ms | 2.87 | 6.77 | 9.59 | 6.97 | 8.40 |
| 流式 | 1920 ms | 2.75 | 6.33 | 9.43 | 6.58 | 7.88 |
| 离线 | — | 2.56 | 5.56 | 9.17 | 5.83 | 7.06 |

横评（同一批榜单，AVG 越小越好）：Qwen3-ASR-1.7B 4.88 < Qwen3-ASR-0.6B 5.70 < **X-ASR 离线 6.04** < SenseVoice-small 6.76 < VibeVoice-ASR 9.79。
即：**在 0.16B 这个量级上它是当前公开榜最优的中英双语模型**，且是少数"原生流式"的。

> 风险：技术报告标注 "Coming Soon"，指标为自报；发布仅半年，社区长尾问题未知。决策上建议先 A/B，别一次押死。

### 2.3 为什么不选"看起来最省事"的那几个

- **Whisper 系**：中文 small 明显弱于 X-ASR；且 Whisper 是"30 s 窗口 + 语言模型自由发挥"，**遇到纯音乐段会幻觉出"谢谢观看""字幕由…提供"这类句子**——广播里音乐占比很高，这是致命伤。转写器（transducer）在无语音时基本只吐零星 token，配合置信度过滤可以干净丢弃。
- **Android `SpeechRecognizer`**：API 只接受麦克风输入，喂不进应用内音频；`createOnDeviceSpeechRecognizer` 也一样。除非用 `AudioPlaybackCapture`（需 MediaProjection 授权弹窗）把声音录回来再"外放-录回"，音质和延迟都不可接受。
- **Vosk**：模型小、能跑，但 2023 年后基本停更，中文标点和口语化识别差距明显，做完大概率要推倒重来。
- **Qwen3-ASR**：精度确实最高，但 0.6B/1.7B 自回归解码在手机上做"实时字幕"延迟与功耗都不达标；只适合作为 P3 的"导出整段文字/SRT"离线功能。

### 2.4 Apple Speech 的真实边界（iOS 用）

- `SFSpeechRecognizer`（iOS 13+）：`requiresOnDeviceRecognition = true` 可强制本地；`addsPunctuation`、`shouldReportPartialResults` 都有；但**一次任务约 1 分钟上限**，要循环重建；**语种要指定**（zh-CN 或 en-US），中英混说会被"翻译"成目标语种的字，效果一般；无词级时间戳。
- `SpeechTranscriber`（iOS 26+，新 `SpeechAnalyzer` 框架）：流式、有 `volatileResults`（部分结果）、长音频友好、质量最好，是 iOS 上的**首选**。代价：只有 Swift API（Kotlin/Native 用不了），需要在 `iosApp` 里加一层 ~150 行 Swift 胶水；首次使用要下载系统模型（`AssetInventory`），需要联网一次。
- 两者都**只需"语音识别"授权**（`NSSpeechRecognitionUsageDescription`），因为我们只往里面灌 buffer，不碰麦克风。

---

## 3. 关键技术点：怎么把"正在播放的声音"喂给 ASR

### 3.1 三条路线

| 路线 | 做法 | 优点 | 缺点 | 适用 |
| --- | --- | --- | --- | --- |
| **A. 解码后旁路（tee）** | 在播放器的 PCM 输出环节复制一份 | 零额外网络/解码，音画天然同步，不打扰播放 | 要能插进播放管线 | ✅ Android（ExoPlayer 支持）、✅ 桌面（自己写的泵） |
| **B. 二次解码** | 另开一路连接拉同一个流，自己解码出 PCM | 完全不动播放器 | 双倍流量/CPU；与播放有固定 1–3 s 偏移；HLS 难 | ⚠️ iOS 的现实选择 |
| **C. 系统级录制** | Android `AudioPlaybackCapture` / iOS ReplayKit | 通用 | 需授权弹窗；重编码一次，延迟和音质都差；iOS 根本不给 | ✗ |

### 3.2 Android：ExoPlayer PCM tee（推荐）

Media3 1.8.0 支持在 `DefaultAudioSink` 上挂自定义 `AudioProcessor[]`（已核对本版本 API：`DefaultAudioSink.Builder.setAudioProcessors`，`BaseAudioProcessor` 在 `media3-common`）。思路：写一个**直通**的 processor，把输入字节复制给 ASR，再原样吐出。

```kotlin
// androidMain/.../playback/PcmTeeProcessor.kt
@UnstableApi
class PcmTeeProcessor(
    private val onPcm: (bytes: ByteArray, format: AudioProcessor.AudioFormat) -> Unit,
) : BaseAudioProcessor() {

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat) = inputAudioFormat

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val copy = ByteArray(size)
        inputBuffer.get(copy)                 // 消耗输入
        onPcm(copy, inputAudioFormat)         // 旁路给 ASR（必须非阻塞！）
        val out = replaceOutputBuffer(size)   // 原样输出，播放音质不变
        out.put(copy).flip()
    }
}
```

```kotlin
// 在 PlaybackService 里换掉 RenderersFactory
@UnstableApi
class TeeRenderersFactory(context: Context, private val tee: PcmTeeProcessor) :
    DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink? = DefaultAudioSink.Builder(context)
        .setAudioProcessors(arrayOf(tee))
        .setEnableFloatOutput(enableFloatOutput)
        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
        .build()
}
```

要点与坑：

1. **绝不能把输出格式改成 16 kHz 单声道**（那会把用户听到的声音也毁掉）。tee 只复制，重采样放在后台线程做。
2. `queueInput` 跑在**音频线程**上，**禁止**在里面做 ONNX 推理或阻塞队列；一律丢进有界队列，满了丢最旧帧（字幕宁可少一句，不能卡音）。
3. 典型格式是 44.1 kHz 立体声 int16（也可能是 48 kHz / float）→ 后台线程做**降混 + 有理数重采样到 16 kHz mono float**（44100:16000 = 441:160，线性插值 + 一阶低通够用；也可复用 media3 的 `Sonic`）。
4. **音频 offload 自查**：若电台走了硬件直通（offload），`queueInput` 不会被调用，tee 收不到数据。上线前用 offload 相关回调确认；必要时显式关掉 offload（代价是功耗略升，但只有开字幕时才付）。
5. 切台/暂停/错误时记得 `flush` 语义：tee 要清空自己的缓存与 ASR 流状态，否则上一台的话会串到下一台。
6. `AudioPlaybackCapture` 作为兜底（需要 `MediaProjection` 授权）不推荐：它录的是"重编码后的输出"，还多一层 AEC/增益处理。
7. 无需任何权限（不碰麦克风），这是 tee 方案最大的好处。

### 3.3 iOS：拿不到 PCM 是这事的真正成本

`AVPlayer`（当前 iOS 播放实现）**不会暴露任何 PCM**，系统也没有"进程内音频 tap"这种 API。三条出路：

**路线 B-1（P1，推荐先做）——第二路连接自己解码，不动播放器**

```
URLSession(bytes, 带 Icy-MetaData: 0)
   → AudioFileStreamOpen / AudioFileStreamParseBytes   (解析 MP3 / ADTS-AAC 包)
   → AudioConverterRef                                  (转 16 kHz / mono / Float32)
   → 缓冲 → 识别器
```
- 优点：`IosAudioPlayer` 一行不改，风险最低；MP3/AAC 是 Radio Browser 的主流，覆盖率够。
- 缺点：多一份流量与一份解码 CPU；与播放存在**固定 1–3 s 偏移**（两路各自从"连接时刻"开始读，偏移基本恒定，不会持续增长）；**HLS 电台做不了**（要解析 m3u8 + 分片），这类电台在 iOS 上就不出字幕。
- 实现位置：可以直接写在 `iosMain`（Kotlin/Native 能调 `platform.AudioToolbox` 的 `AudioFileStream*` / `AudioConverter*`，以及 `platform.Speech`），不需要 Swift。约 300–400 行。

**路线 B-2（P2）——用 `AVAudioEngine` 重写 iOS 播放**

`AVAudioPlayerNode` + 上面的解码器 → `mainMixerNode`，在 mixer 上 `installTap` 拿 PCM（与用户听到的严格同源同刻），再用 `AVAudioConverter` 转 16 kHz。
- 优点：音画严格同步、单路解码、顺手解锁音量/淡入淡出等能力，也是将来把 X-ASR 搬上 iOS 的前提。
- 缺点：失去 `AVPlayer` 原生 HLS；要么接受"HLS 无字幕"，要么维护 AVPlayer/AVAudioEngine 两套后端；还要自己处理 ICY、断流重连、中断恢复——现在这些是 AVPlayer 白送的。
- 结论：**除非确定要长期投入 iOS 字幕，否则不要一上来就重写播放器。**

**路线 C 不成立**：iOS 没有 ReplayKit 音频采集、也没有 `AudioHardwareCreateProcessTap`（那是 macOS）。

授权：仅 `NSSpeechRecognitionUsageDescription`（Apple 路径）；自己解码 + 本地模型（X-ASR/WhisperKit）连这个都不需要。

### 3.4 桌面：最省事（已落地）

`DesktopAudioPlayer.playOnce()` 里已经有 `ShortArray/ByteBuffer` 的 PCM（`frame.toPcm16()`）。现在在
`line.write(...)` 之后直接 `PcmFeed.publish(PcmFrame(...))`，把实际送到扬声器的同一份样本交给识别引擎；
`trySend` + 有界丢旧队列保证解码跟不上时只会少几个词，不会卡播放。重采样仍用共享的 Kotlin 实现。

### 3.5 三端共享的预处理

放在 `commonMain`，三端复用，保证行为一致：

```kotlin
// commonMain/asr/PcmFeed.kt —— 有界、丢旧、绝不阻塞音频线程
object PcmFeed {
    private val channel = Channel<FloatArray>(capacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val samples: ReceiveChannel<FloatArray> get() = channel
    fun pushRaw(pcm16le: ByteArray, sampleRate: Int, channels: Int) { /* 降混 + 重采样 16k → channel.trySend */ }
}

// commonMain/asr/Resampler.kt —— 流式、保相位（跨 chunk 连续）
class MonoResampler(targetRate: Int = 16_000) {
    fun process(interleaved: ShortArray, channels: Int, sampleRate: Int): FloatArray
}
```

---

## 4. 引擎接入（sherpa-onnx）

### 4.1 模型与文件

480 ms 流式标点 int8（`sherpa-onnx-x-asr-480ms-streaming-zipformer-transducer-zh-en-punct-int8-2026-06-05`，约 **134 MB** 压缩包）：

```
encoder.int8.onnx   decoder.onnx   joiner.int8.onnx   tokens.txt   bpe.model
```

备用/降级：160 ms（延迟最低、精度略降）、960 ms（更稳）、`-punct` 去掉（省一点但没标点不建议）。
同门还有**非流式** X-ASR（136 MB）与 SenseVoice（163 MB），可作为"模型可插拔"的第二选择。

### 4.2 识别循环（Kotlin，Android/桌面同一份）

```kotlin
val modelDir = "/data/user/0/com.netradio.app/files/asr/x-asr-480ms"

val transducer = OnlineTransducerModelConfig.builder()
    .setEncoder("$modelDir/encoder.int8.onnx")
    .setDecoder("$modelDir/decoder.onnx")
    .setJoiner("$modelDir/joiner.int8.onnx")
    .build()

val modelConfig = OnlineModelConfig.builder()
    .setTransducer(transducer)
    .setTokens("$modelDir/tokens.txt")
    .setNumThreads(2)          // 旗舰机 2 线程足够；3 线程收益很小、发热明显
    .setDebug(false)
    .build()

val config = OnlineRecognizerConfig.builder()
    .setOnlineModelConfig(modelConfig)
    .setDecodingMethod("greedy_search")
    .setEnableEndpoint(true)
    .setEndpointConfig(
        EndpointConfig.builder()
            .setRule1(EndpointRule.builder().setMustContainNonSilence(false).setMinTrailingSilence(1.2f).setMinUtteranceLength(0f).build())
            .setRule2(EndpointRule.builder().setMustContainNonSilence(true).setMinTrailingSilence(0.8f).setMinUtteranceLength(0f).build())
            .setRule3(EndpointRule.builder().setMustContainNonSilence(false).setMinTrailingSilence(0f).setMinUtteranceLength(15f).build())
            .build()
    )
    .build()

val recognizer = OnlineRecognizer(config)
val stream = recognizer.createStream()

// 每来一块 16k mono float：
fun onSamples(samples: FloatArray) {
    stream.acceptWaveform(samples, 16_000)
    while (recognizer.isReady(stream)) recognizer.decode(stream)

    val result = recognizer.getResult(stream)
    val text = result.getText()
    val conf = result.getYsProbs()?.let { if (it.isEmpty()) 0f else it.average().toFloat() } ?: 0f

    if (recognizer.isEndpoint(stream)) {
        if (text.isNotBlank() && conf > CONF_THRESHOLD) emitFinal(text)
        recognizer.reset(stream)
    } else if (text.isNotBlank()) {
        emitPartial(text)          // 部分结果，UI 用半透明显示
    }
}
```

两个小技巧：

- `ys_probs` 的均值可以当**置信度**：音乐段/噪声段经常出现"字很少、概率很低"的输出，`conf < 0.45` 且字数 < 3 就丢弃，能显著减少乱码字幕。
- 句末 1.2 s 静音才定稿（`rule1`），比默认 2.4 s 更跟手；最长 15 s 强制断句（`rule3`），避免唱段/长段口播憋出一整屏。

### 4.3 字幕数据模型

```kotlin
data class SubtitleLine(val id: Long, val text: String, val isFinal: Boolean)

interface SubtitleEngine {
    val status: StateFlow<AsrStatus>      // OFF / LOADING / RUNNING / FAILED
    val lines: StateFlow<List<SubtitleLine>>   // 保留最近 3 条
    fun start(); fun stop(); fun reset(); fun release()
}
```

UI 规则（建议）：

- 部分结果（`isFinal = false`）以 60% 透明度显示，定稿后变实色——用户能感知"还在改"。
- 只保留 2–3 行，超出自动上滚；连续 6 s 无新句则整体淡出（音乐段不占屏幕）。
- 放在 `NowPlayingSheet`（大字号 2–3 行）+ `MiniPlayer`（单行滚动）；开关放 `NowPlayingSheet` 里，用 `KeyValueStore` 持久化。

### 4.4 模型管理（别把 134 MB 打进包）

- **不要**放 assets/APK：Play 的 base APK 有限制，且 90% 用户不会开字幕。
- 首次开启字幕时下载 → 存 `filesDir/asr/<model-id>/` → 校验 SHA-256 → 支持断点续传与"删除模型"。
- 国内可达性：GitHub release 直连很慢，建议**自托管对象存储或 ModelScope 镜像**，并在 UI 上标注体积、仅 Wi-Fi 下载。
- 版本化：目录名带日期（`x-asr-480ms-2026-06-05`），换模型就是换目录，出问题能一键回退。

### 4.5 各端要改的文件

| 平台 | 改动 |
| --- | --- |
| **common** | 新增 `asr/SubtitleEngine.kt`、`asr/PcmFeed.kt`、`asr/Resampler.kt`；`AppContainer` 装配；`RadioStore` 暴露 `subtitles`/`toggleSubtitles()`；`NowPlayingSheet` + `MiniPlayer` 加字幕区；`KeyValueStore` 存开关 |
| **android** | `PlaybackService` 挂 `TeeRenderersFactory`；新增 `playback/PcmTeeProcessor.kt`、`asr/SherpaSubtitleEngine.kt`；`build.gradle.kts` 加 `implementation(files("libs/sherpa-onnx-2.0.3.aar"))` + `ndk { abiFilters += "arm64-v8a" }`（AAR 四个 ABI 共 49 MB，只留 arm64 可大幅瘦身） |
| **desktop** | 已实现：`DesktopAudioPlayer.playOnce()` 在写扬声器后 `PcmFeed.publish(...)`；`DesktopSubtitleEngine` 只适配 JVM builder API，会话循环复用 `StreamingSubtitleEngine`；依赖用 release 里的 `sherpa-onnx-jvm-2.0.3.jar` + `sherpa-onnx-native-lib-<os>-<arch>-2.0.3.jar`（`scripts/fetch-sherpa-onnx-desktop.sh` 拉取，比 JitPack 可复现） |
| **ios** | 新增 `asr/IcyPcmDecoder.kt`（AudioFileStream + AudioConverter）+ `asr/AppleSpeechSubtitleEngine.kt`（`platform.Speech`）；`Info.plist` 加 `NSSpeechRecognitionUsageDescription`；P1.5 在 `iosApp` 加 `SpeechTranscriberShim.swift` 并在 `MainViewController` 注册回调 |

---

## 5. 实施计划

| 阶段 | 内容 | 产出 | 估时 |
| --- | --- | --- | --- |
| **P0 验证** | 桌面端接 sherpa-onnx + X-ASR，用真实电台 PCM 跑通，录 10 段口播算 CER/WER 与主观可用度 | 一个"能不能用"的结论 + RTF/延迟实测 | 2–3 天 |
| **P1 Android** | tee processor + 识别循环 + UI + 模型下载/删除 | 真机可用（8 Gen 2 以上） | 3–4 天 |
| **P2 iOS** | 第二路解码 + Apple Speech（SFSpeechRecognizer 兜底 → iOS 26 SpeechTranscriber） | MP3/AAC 电台有字幕，HLS 明确不支持 | 5–8 天 |
| **P3 打磨** | VAD/置信度门控、音乐段抑制、切台重置、后台策略、热词（电台名/节目名 → sherpa 的 hotwords 上下文偏置）、可选导出 SRT | 观感与耗电达标 | 3 天 |

**后台策略（P1 就要定）**：字幕只在"正在播放 + App 在前台"时跑。`PlaybackService` 是前台服务，技术上可以继续识别，但息屏持续推理既费电又没人看；离开前台 5 s 后停推理、清空 `PcmFeed`，回来再预热。

---

## 6. 风险清单

| 风险 | 影响 | 缓解 |
| --- | --- | --- |
| **音乐段乱输出** | 字幕刷出无意义文字 | 置信度阈值 + 最短长度过滤；可选 silero-VAD 门控；可选 sherpa 的音频打标（music/speech）二分类 |
| **iOS 拿不到 PCM** | 工期最大不确定项 | P1 用第二路连接绕开；先只承诺 MP3/AAC 电台；HLS 明确不支持 |
| **Apple Speech 中英混说差** | iOS 上"API / iPhone"这类词会被写成中文音译 | P1.5 SpeechTranscriber；或 P2 上 X-ASR 统一 |
| **双路漂移（iOS）** | 字幕比声音晚 1–3 s | 固定偏移可接受；若某台缓冲差，允许用户微调；切台时重建 |
| **模型自报指标、发布仅半年** | 实际广播效果可能低于榜单 | P0 用真实电台验证；模型目录可插拔，随时换 SenseVoice / Paraformer / 后续版本 |
| **耗电与发热** | 长时间播放 + 推理 | 2 线程 int8；离开前台停推理；提供"字幕质量/省电"两档（480 ms ↔ 960 ms） |
| **AAR 体积 / ABI** | 包体变大 | 只保留 arm64-v8a；模型走下载 |
| **音频 offload 与 tee 冲突** | tee 收不到数据 | 自查 offload 回调；必要时显式关闭 |
| **许可** | 分发风险 | sherpa-onnx / X-ASR / Whisper / WhisperKit 均为 Apache-2.0 或 MIT；SenseVoice 是 FunASR 自带许可，商用前单独确认 |

---

## 7. 验收与实测

1. **RTF**：`推理耗时 / 音频时长`，目标 < 0.3（旗舰机 480 ms 模型）。桌面参考值 0.012（Mac，官方示例），手机通常 0.1–0.2。
2. **端到端延迟**：从"主播说完一句话"到"字幕定稿"目标 < 1.5 s（480 ms 分块 + 1.2 s 端点 ≈ 1.2–1.5 s，符合）。
3. **准确率**：自建 20 段真实电台口播（中/英/混说各若干），人工转写后算 CER/WER。可用目标：中文口播 CER ≤ 12%，英文 WER ≤ 15%，混说句可读。
4. **空转率**：纯音乐 5 分钟，字幕输出字符数应 < 20（衡量"不瞎编"）。
5. **功耗**：8 Gen 3 机型，息屏播放 30 分钟，开/关字幕对比掉电百分比（目标差值 < 3%）。
6. **主观**：字幕"跳变"（部分结果被大改）频率、断句是否自然。

---

## 8. 参考资料

- sherpa-onnx（v2.0.3，2026-11）：<https://github.com/k2-fsa/sherpa-onnx> · 文档 <https://k2-fsa.github.io/sherpa/onnx/>
- X-ASR：<https://github.com/Gilgamesh-J/X-ASR> · 模型 <https://huggingface.co/GilgameshWind/X-ASR-zh-en>
- X-ASR 在 sherpa-onnx 中的用法：<https://k2-fsa.github.io/sherpa/onnx/x-asr/index.html>
- 模型下载（含 X-ASR / SenseVoice）：<https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models>
- Media3 音频处理（`AudioProcessor` / `DefaultAudioSink`）：<https://developer.android.com/media/media3/exoplayer/customization>
- Apple `SpeechAnalyzer` / `SpeechTranscriber`（iOS 26+）：<https://developer.apple.com/documentation/speech/speechanalyzer>
- WhisperKit（iOS 备选）：<https://github.com/argmaxinc/argmax-oss-swift>
- whisper.cpp：<https://github.com/ggml-org/whisper.cpp>

---

## 附录 A：不写 App 代码，30 分钟先验证模型成色

P0 阶段最怕"接完才发现效果不行"。先用 Python 在电脑上把真实电台录一段、跑通流式识别，再决定投入：

```bash
pip install sherpa-onnx soundfile requests

cd /tmp && mkdir -p asr && cd asr
# 134 MB。国内慢的话换 ModelScope 镜像，或让 sherpa-onnx 官方脚本走镜像
wget https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/\
sherpa-onnx-x-asr-480ms-streaming-zipformer-transducer-zh-en-punct-int8-2026-06-05.tar.bz2
tar xf *.tar.bz2
```

```python
# stream_demo.py —— 把任意一个 16 kHz 单声道 wav 按 0.2 s 分块"假装是直播"喂进去
import sherpa_onnx, soundfile as sf, numpy as np

d = "sherpa-onnx-x-asr-480ms-streaming-zipformer-transducer-zh-en-punct-int8-2026-06-05"
rec = sherpa_onnx.OnlineRecognizer.from_transducer(
    tokens=f"{d}/tokens.txt", encoder=f"{d}/encoder.int8.onnx",
    decoder=f"{d}/decoder.onnx", joiner=f"{d}/joiner.int8.onnx",
    num_threads=2, sample_rate=16000, feature_dim=80,
    decoding_method="greedy_search",
    enable_endpoint_detection=True, rule1_min_trailing_silence=1.2,
)
samples, sr = sf.read("radio_clip_16k.wav", dtype="float32")
assert sr == 16000 and samples.ndim == 1
s = rec.create_stream()
last = ""
for i in range(0, len(samples), 3200):          # 0.2 s
    s.accept_waveform(16000, samples[i:i + 3200])
    while rec.is_ready(s):
        rec.decode_stream(s)
    text = rec.get_result(s).strip()
    if text and text != last:
        print("\r" + text[-60:], end="", flush=True)
        last = text
    if rec.is_endpoint(s):
        print("\n--- 定稿 ---")
        rec.reset(s)
        last = ""
```

录测试音频（任意电台，转成 16 k 单声道）：

```bash
# 用 ffmpeg 边听边录 60 s；换成你要评估的电台 URL
ffmpeg -i "http://example.com/stream.mp3" -t 60 -ac 1 -ar 16000 radio_clip_16k.wav
```

看三件事：① 口播段能不能读、标点是否自然；② 中英混说句（品牌名、数字）是否崩；③ 音乐段是不是安静地不出字。三条都过关，再按 §5 排期。

---

## 9. 实现状态（Android / 桌面已落地）

### 9.1 代码结构

```
commonMain/asr/
  SubtitleState.kt          SubtitleLine / SubtitleStatus / SubtitleState
  SubtitleEngine.kt         三端统一的引擎接口 + UnsupportedSubtitleEngine（iOS 占位）
  StreamingSubtitleEngine.kt 两端共享：会话循环、端点、语音/音乐门控、模型生命周期、RTF 日志
  PcmFeed.kt                播放器 → 引擎的无锁有界队列（丢旧帧，不阻塞音频线程）+ PCM 解码
  MonoResampler.kt          流式降混 + 44.1k→16k 三次 Hermite 重采样（跨块保相位）
  AsrModel.kt               模型目录（id / 体积 / URL / 归档格式 / 文件名）+ AsrModelStore 接口

androidMain/asr/
  PcmTeeProcessor.kt        media3 直通 AudioProcessor：复制一份 PCM，播放格式不变
  AndroidSubtitleEngine.kt  只适配 AAR 的 Kotlin API（构造 + 结果读取）
  AndroidAsrModelStore.kt   下载/资产拷贝 + tar.bz2/zip 解包（校验完整性、失败不留残骸）
androidMain/playback/
  TeeRenderersFactory.kt    把 tee 挂进 DefaultAudioSink，并关掉 offload（否则拿不到 PCM）

desktopMain/asr/
  DesktopSubtitleEngine.kt  只适配 JVM JAR 的 builder API（构造 + 结果读取）
  DesktopAsrModelStore.kt   HttpURLConnection 下载 + tar.bz2/zip 解包到用户数据目录
desktopMain/player/
  DesktopAudioPlayer.kt     写 SourceDataLine 后把同一份 PCM publish 到 PcmFeed

commonMain/ui + presentation/
  RadioStore：字幕开关持久化、跟随播放启停、切台重置、前台可见性门控
  NowPlayingSheet：开关 + 下载进度 + 4 行字幕（部分结果半透明）
  FullscreenSubtitles：全屏字幕阅读，行数随屏幕高度自适应
  MiniPlayer：副标题行优先显示最新一句字幕
```

### 9.2 实测（2 线程 int8）

Android（模拟器 arm64，1240×2200）：

| 指标 | 实测 |
| --- | --- |
| 模型加载 | **2.6 s**（带 `modelType=zipformer2` 提示，避免 sherpa 的二次加载探测） |
| 解码 RTF | **0.12–0.17**（即 1 秒音频花 0.12–0.17 秒算；真机通常更快） |
| 常驻内存 | ~430 MB PSS（含 Compose UI 与 debug 构建，release + R8 会低不少） |
| 首次下载 | 128 MB 压缩包，模拟器 20 s 内下完；解包（纯 Java bzip2）约 1–2 分钟 |

桌面（macOS arm64，JDK 17，M 系列）：

| 指标 | 实测 |
| --- | --- |
| 模型加载 | **1.7 s**（`modelType=zipformer2`，JVM 原生库直接从 JAR 解出到临时目录） |
| 端到端 | `DesktopSubtitleEngine` + 真实 168 MB 模型，测试 WAV 经 `PcmFeed` 流式喂入，稳定输出整句与端点 |
| 打包 | 安装包内置 `sherpa-onnx-jvm` + 本机 `native-lib`（约 10 MB）与 `commons-compress`；下载走 `java.base` 自带 HTTP，无需额外 jlink 模块 |

### 9.3 三个只有实测才会发现的问题

1. **`ysProbs` 是对数概率，不是概率**。直接拿它和 0.42 比较等于把门控关掉了（对数概率几乎恒为负）。
   取平均后 `exp()` 才是可比的几何平均概率：实测**清晰新闻播报 p≈0.61–0.79，音乐/演唱段 p≈0.22–0.38**，
   阈值定在 `p<0.35 丢弃`、`短句（≤6 字符）且 p<0.45 丢弃`，两边都不误伤。
2. **模型加载不可取消**。早期实现用"翻一下 desired 开关"来重启会话，结果两次 165 MB 的 ORT 会话并行加载，
   在 2 GB 设备上直接卡住两分钟。现在用 `Mutex` 串行化加载，并在加载后检查协程是否已被取消。
3. **端点别开太大**。默认 rule3（最长句）20 s，新闻口播会憋出 240 字的巨型"一行"，在 4 行字幕位里被截断。
   改成 6 s，配合 1.2 s 静音断句，每句约 60–110 字，读起来刚好。

### 9.4 已知取舍

- Android 字幕只在 **App 在前台且正在播放** 时运行（`MainActivity.onStart/onStop` → `RadioStore.setUiVisible`），
  息屏继续识别既费电也没人看；桌面在窗口未最小化且正在播放时运行。
- 为了能拿到 PCM，播放器这一条链路**关掉了音频 offload**（硬件直通会让 `AudioProcessor` 收不到数据）。
  代价是走字幕时功耗略高于纯播放；不开字幕时 `PcmFeed.enabled=false`，不再复制任何数据。
- 纯音乐/演唱段会被门控压掉大部分，但带清晰人声的歌曲仍可能出字幕——这是转写式模型的固有行为，
  要彻底区分需要再加一个音乐/语音二分类器。
- 模型与 URL 都集中在 `AsrModels.Default`，换模型（160 ms / 960 ms / SenseVoice）只改这一处。

### 9.5 下一步

1. **iOS**：按 §3.3 走"第二路解码 + Apple Speech"，或重写播放器换 `AVAudioEngine` 后复用 X-ASR。
2. **体验**：silero-VAD 前置门控（省算力）、热词偏置（台名/节目名）、导出 SRT、字幕字号设置。
3. **桌面分发**：Windows/Linux 安装包各自在对应系统上构建，脚本与 Gradle 已按宿主平台自动选择 native 包。

### 9.6 分发形态（flavor × ABI）

| 变体 | 模型从哪来 | arm64-v8a | 说明 |
| --- | --- | --- | --- |
| `online` | 首次开字幕时下载 128 MB 归档 | 48 MB | 默认，包小；依赖网络 |
| `bundled` | 归档就在 APK assets 里，首次开字幕直接解压 | 176 MB | 免下载；APK + 数据目录都变大 |

- 只出 ABI 分包，没有 universal：ONNX Runtime + sherpa-onnx 在 arm64 上约 31 MB，
  对其它架构是纯负担（universal 包 143 MB，arm64 单包 48 MB）。
- `bundled` 的归档在 assets 里**不能设 noCompress**：Android 的 `AssetManager.open()` 对
  未压缩的大 asset 会抛 `FileNotFoundException`（即使 `assets.list()` 能看到它）。
  保持默认压缩即可（bz2 本身不可压，APK 体积不受影响）。
- 两个变体的差别只在 `BuildConfig.BUNDLED_MODEL`；`AndroidAsrModelStore` 用同一条
  "落到 cache → 解包 → 校验 → 原子换入" 的路径，所以 `bundled` 也有失败不留残骸的保证。
