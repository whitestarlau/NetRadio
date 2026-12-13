# NetRadio

一个用 **Kotlin Multiplatform + Compose Multiplatform** 写的免费网络收音机。数据来自
[Radio Browser](https://www.radio-browser.info/) 社区目录（免注册、无需 API Key）。
**三端都能真正出声**：Android 用 Media3/ExoPlayer，桌面用 FFmpeg（JavaCV）+ Java Sound，iOS 用系统 AVPlayer。

界面支持**中文 / English**，默认跟随系统语言，也可以在设置页手动切换；暖奶油底色 + 珊瑚橙主色，支持系统深色模式。

---

## 功能

- **发现**：全球热门电台（按收听热度排序）、11 个流派筛选、国家/地区筛选（210+ 个国家，带中文名与旗帜 emoji）。
- **搜索**：名称 + 流派并行搜索，400ms 防抖，结果按热度排序，带竞态保护。
- **收藏**：本地持久化（最多 200 条），杀掉进程重启后依然存在。
- **播放（Android）**：Media3 ExoPlayer 前台服务播放，通知栏媒体控制，锁屏/蓝牙按键，音频焦点，拔耳机自动暂停，支持 HLS 与明文 HTTP 流；解析 ICY 元数据，实时显示当前曲目。
- **迷你播放器 / 正在播放页**：封面、均衡器动画、状态、码率胶囊、收藏、暂停/继续、停止、错误重试。
- **实时字幕（Android / 桌面）**：**完全本地**的中英双语流式识别——直接把播放器解码后的 PCM 旁路一份喂给
  sherpa-onnx + X-ASR（0.16B / int8），边说边出字、自带标点，音乐段自动闭嘴。两端共用同一套识别循环
  （`StreamingSubtitleEngine`），只是 Android 走 AAR、桌面走预编译的 JVM JAR。模型按需下载（约 168 MB），
  不进安装包；不碰麦克风、不需要录音权限、不上传任何音频。字幕卡片右上角有放大按钮，可进入全屏阅读，
  全屏行数随屏幕高度自适应（不再受四行限制）；全屏里可以上下拖动查看历史，手动滚动后自动跟随暂停，
  新句子既不会把页面滚走，也不会挪动正在读的那一行；底部"回到最新"按钮一键回到实时位置。
  架构与选型见 [docs/asr-research.md](docs/asr-research.md)。
- **点词查义（Android / 桌面）**：字幕里**点任意英文单词**，就地弹出音标、词性和中文释义；点动词/形容词变形会
  告诉你它来自哪个原形（"wants → want 的第三人称单数"），点这行提示可以跳到原形。词典**离线**内置在
  安装包里（ECDICT 裁剪版，4.4 MB / 5.8 万词 + 3.2 万词形），不联网、不需要任何 API Key。
- **播放（桌面）**：FFmpeg 解码（MP3/AAC/OGG/OPUS/HLS），Java Sound 输出；缓冲、断流自动重连、首次连接读取 ICY 节目名。
- **播放（iOS）**：AVPlayer + AVAudioSession，支持后台音频、锁屏信息与耳机/锁屏远程控制。
- **多语言与设置**：完整的中文 / English 界面文案；语言偏好持久化，默认跟随系统，设置页可随时切换并立即生效。
- **三端共享**：同一套 UI、状态机与 `AudioPlayer` 接口，只有音频后端按平台不同。

---

## 技术栈

| 组件 | 版本 |
| --- | --- |
| Kotlin | 2.2.21 |
| Compose Multiplatform | 1.9.3 |
| AGP | 8.13.0 |
| Gradle | 8.14.3 |
| Ktor | 3.3.3 |
| kotlinx-coroutines | 1.10.2 |
| kotlinx-serialization | 1.9.0 |
| Coil | 3.3.0 |
| androidx.activity:activity-compose | 1.10.1 |
| Media3 | 1.8.0 |
| sherpa-onnx（本地 ASR） | 2.0.3（Android AAR / 桌面 JVM JAR） |
| ECDICT（离线英汉词典数据，MIT） | 词条数据快照 |
| JavaCV / FFmpeg | 1.5.14 / 8.1.2 |
| AVPlayer / AVAudioSession | 系统自带（iOS 15+） |

- JDK 17，Android SDK 36（compileSdk/targetSdk 36，minSdk 26），JVM target 17。
- 单个模块 `:composeApp`，手动依赖装配（无 Koin/Hilt），无 Navigation 库，无 Room/DataStore。
- 不用 WebView、不登录、不接广告/分析 SDK。

---

## 运行方式

### 前置

- JDK 17（`java -version` 应显示 17）。若系统默认 JDK 不是 17，构建前指定：
  `export JAVA_HOME=/path/to/jdk-17`
- Android SDK 36，Build Tools 35+
- `local.properties` 指向 SDK（`sdk.dir=/path/to/Android/sdk`），Android Studio 会自动生成
- iOS 构建还需要 Xcode 及其命令行工具（Kotlin/Native 首次会下载约 1GB 工具链）
- Android 首次构建前拉取本地识别 SDK（50 MB，AAR 不入库）：`./scripts/fetch-sherpa-onnx.sh`
- 桌面构建前拉取桌面识别 SDK（API JAR + 本机原生包，约 10 MB）：`./scripts/fetch-sherpa-onnx-desktop.sh`
- 要打 **bundled** 变体（模型打进 APK）还要多一步：`./scripts/fetch-model.sh`（128 MB，同样不入库）

### Android

```bash
./gradlew :composeApp:assembleDebug
adb install -r composeApp/build/outputs/apk/debug/composeApp-debug.apk
adb shell am start -n com.netradio.app/.MainActivity
```

Android 13+ 首次启动会请求通知权限（`POST_NOTIFICATIONS`）；不授权时前台服务通知不可见，但播放仍可继续。

### 桌面（JVM）

```bash
./scripts/run-desktop.sh
```

脚本会自动选择 JDK 17（优先项目自带的 `.toolchain/jdk17`，其次系统的 JDK 17），检查/拉取桌面字幕
SDK，然后启动 Gradle。也可以手动执行等价命令：

```bash
export JAVA_HOME="$PWD/.toolchain/jdk17/Contents/Home"
./scripts/fetch-sherpa-onnx-desktop.sh
./gradlew :composeApp:run
```

从源码启动的是普通 JVM 进程：应用会把名字（`NetRadio`）和图标挂到 Dock / 任务栏 / 窗口上，
但活动监视器（Windows 任务管理器）里的进程名仍是 `java`。想要完整的应用身份——进程名、图标、
安装包——用打包产物：

```bash
./gradlew :composeApp:createDistributable
open composeApp/build/compose/binaries/main/app/NetRadio.app   # macOS
```

默认窗口 480×920。播放、实时字幕、点词查义均可用。首次开启字幕会下载约 128 MB 压缩包（解包后约
165 MB），存到 `~/Library/Application Support/NetRadio/asr/`（Windows 为 `%APPDATA%\NetRadio`，
Linux 为 `$XDG_DATA_HOME/NetRadio`）；下载完成后离线可用。桌面安装包只携带构建机平台的原生包，
换平台需在对应系统上各构建一次。

打包本机安装包：

```bash
./gradlew :composeApp:packageDmg     # macOS
./gradlew :composeApp:packageMsi     # Windows
./gradlew :composeApp:packageDeb     # Linux
```

### iOS

仓库自带可直接打开的 Xcode 工程：`iosApp/iosApp.xcodeproj`（scheme `NetRadio`）。

```bash
open iosApp/iosApp.xcodeproj     # 选一个模拟器，⌘R
```

工程里的 "Build Kotlin Framework" 脚本阶段会自动调用 Gradle 编译 Kotlin framework 并放到
`composeApp/build/xcode-frameworks/Debug/<SDK_NAME>/`，因此不需要手动 `embedAndSign`。
脚本会用 `/usr/libexec/java_home -v 17` 兜底找 JDK 17。

也可以只用命令行验证 Kotlin 侧：

```bash
./gradlew :composeApp:linkDebugFrameworkIosSimulatorArm64   # → composeApp/build/bin/iosSimulatorArm64/debugFramework/ComposeApp.framework
./gradlew :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosX64
```

framework 为静态库（baseName `ComposeApp`，`isStatic = true`）。如果你要接自己的工程，记得：

- **ATS**：`NSAppTransportSecurity` 里开 `NSAllowsArbitraryLoads` / `NSAllowsArbitraryLoadsInMedia`，
  否则大量 `http://` 电台会被系统直接拒绝，表现为「这个电台的地址被系统安全策略拦截」。
- **后台播放**：`UIBackgroundModes = [audio]`。
- 部署目标建议 ≥ 15.0（`AVAudioSession` 语义完整），并与 Kotlin 链接时使用的
  `IPHONEOS_DEPLOYMENT_TARGET` 保持一致，否则会出现 framework 构建版本高于 App 的链接警告。

---

## Release 打包与签名

1. 生成密钥（**密码自定，不要提交到仓库**）：

```bash
keytool -genkeypair -v \
  -keystore keystore/netradio-release.jks \
  -alias netradio -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass <PASSWORD> -keypass <PASSWORD> \
  -dname "CN=NetRadio, OU=Personal, O=NetRadio, L=Shanghai, ST=Shanghai, C=CN"
```

2. 根目录创建 `keystore.properties`：

```properties
storeFile=keystore/netradio-release.jks
storePassword=<PASSWORD>
keyAlias=netradio
keyPassword=<PASSWORD>
```

3. 一条命令打包：`scripts/build-apk.sh` 会自己找 JDK 17、检查缺失的 sherpa-onnx AAR / 模型包、
   跑 Gradle、用 `apksigner`+`aapt` 校验，并按下面的命名把产物复制进 `dist/`：

```bash
./scripts/build-apk.sh                          # 6 个 release APK：online + bundled × 3 ABI
./scripts/build-apk.sh online                   # 只打 online
./scripts/build-apk.sh bundled --abi arm64-v8a  # 只打一个
./scripts/build-apk.sh --debug --install        # 调试包 + adb install -r
./scripts/build-apk.sh --clean --fetch          # clean 重建，顺带补齐缺的二进制依赖
```

`--abi` 接受逗号分隔的任意组合（`arm64-v8a,armeabi-v7a`）；`--no-dist` / `--no-verify` / `--offline`
分别关掉复制、校验和联网；`--` 之后的参数原样传给 Gradle。校验和写到 `dist/SHA256SUMS-<version>.txt`。

### 变体与 ABI

两个 flavor（`model` 维度）× 三种 ABI，各出一个 APK，没有 universal 包：

| Flavor | 说明 | arm64-v8a | armeabi-v7a | x86_64 |
| --- | --- | --- | --- | --- |
| `online` | 首次开字幕时下载 128 MB 模型 | ~48 MB | ~39 MB | ~52 MB |
| `bundled` | 模型打进 APK，首次开字幕直接解压（不再下载） | ~176 MB | ~166 MB | ~180 MB |

```bash
./gradlew :composeApp:assembleOnlineRelease :composeApp:assembleBundledRelease
# 产物：composeApp/build/outputs/apk/<flavor>/release/composeApp-<flavor>-<abi>-release.apk
```

日常用 `./scripts/build-apk.sh` 就行：它执行的正是这两条任务，外加前面那套环境检查和产物校验。

旗舰机只装 `arm64-v8a` 即可；`x86_64` 主要给模拟器/Chromebook；32 位 `x86` 已不再产出。

`composeApp/build.gradle.kts` 会读取 `keystore.properties`：文件不存在时**不报错**，release 用默认方式构建；
文件存在且 `storeFile` 指向的文件真实存在时才挂上 `release` signingConfig。`keystore.properties`、`keystore/`
已写进 `.gitignore`。

> ⚠️ **务必离线备份 `keystore/netradio-release.jks` 和密码**。丢失后无法再对已安装应用做覆盖升级，
> 只能换包名或让用户卸载重装。

> release 与 debug 签名不同，覆盖安装前先 `adb uninstall com.netradio.app`。

---

## 项目结构

```
NetRadio/
├── settings.gradle.kts            # rootProject + 仓库配置（google 限定 androidx/com.android/com.google）
├── build.gradle.kts               # 五个插件 apply false
├── gradle.properties / gradle/libs.versions.toml / gradle/wrapper/
├── composeApp/
│   ├── build.gradle.kts           # KMP targets、依赖、Android、签名、桌面打包
│   └── src/
│       ├── commonMain/kotlin/com/netradio/app/
│       │   ├── App.kt             # 四 Tab 外壳、语言 Provider、MiniPlayer、Sheet/Dialog 挂载
│       │   ├── AppContainer.kt    # 手动装配 + close()
│       │   ├── data/              # Station、Country、HttpClient、KeyValueStore、FavoritesStore、RadioRepository
│       │   ├── asr/               # SubtitleEngine、StreamingSubtitleEngine（两端共享的识别循环）、PcmFeed、MonoResampler
│       │   ├── dictionary/        # Dictionary（TSV 二分查找 + 词形回退）
│       │   ├── i18n/              # AppLanguage（系统语言检测）、AppStrings（中/英文案）、LocalStrings
│       │   ├── player/            # PlaybackState、PlaybackError、AudioPlayer、UnsupportedAudioPlayer
│       │   ├── presentation/      # RadioStore（HomeUiState / SearchUiState / 语言偏好）
│       │   ├── ui/                # Formatting、AboutDialog、theme、components、screens（含 SettingsScreen）、sheets
│       │   └── composeResources/  # files/dict.base.tsv、files/dict.infl.tsv（点词查义的数据）
│       ├── androidMain/           # Application、MainActivity、AndroidKeyValueStore、
│       │                          # AndroidAudioPlayer（Media3）、PlaybackService、Manifest、res
│       ├── desktopMain/           # main.kt（Window + Preferences 存储）、DesktopAudioPlayer（FFmpeg + Java Sound）、
│       │                          # asr/DesktopSubtitleEngine + DesktopAsrModelStore（sherpa-onnx JVM）
│       └── iosMain/               # MainViewController.kt、IosAudioPlayer（AVPlayer + Now Playing）
├── scripts/                       # run-desktop.sh、fetch-sherpa-onnx*.sh、fetch-model.sh、build-dict.py
├── iosApp/                        # 可直接打开的 Xcode 工程（Info.plist 含 ATS / 后台音频）
└── dist/                          # 打包产物
```

---

## 数据层要点

- 三个镜像自动重试：`de1` / `de2` / `all.api.radio-browser.info`，全部失败才抛错；协程取消异常原样抛出。
- 请求头携带 `User-Agent: NetRadio/0.1 (Kotlin Multiplatform)`；超时 20s/10s/20s。
- **国家筛选必须用 `countrycode`**：服务端会忽略 `countrycodeexact` 并返回全球结果。
- 每次请求后做 sanitize：uuid/name 非空、`streamUrl` 以 http 开头、`lastcheckok != 0`、按 uuid 去重、截断到 limit。
- 不做磁盘缓存，每次刷新都走网络。

---

## 点词查义（离线词典）

字幕里的每个英文词都可以点。设计上有三个不得不做的取舍：

1. **数据只留“会听到的词”**。ECDICT 全量是 77 万条 / 63 MB，而广播里出现的词九成在常用词区间。
   [scripts/build-dict.py](scripts/build-dict.py) 按“BNC/COCA 词频 ≤ 6 万 或 柯林斯星级 或 牛津3000 或 考试大纲标签”
   裁剪，再补一份手写口语词表（gonna / wanna / yep…，这些词 ECDICT 从来没排过频），得到
   **5.8 万词头 + 3.2 万词形，4.4 MB**（`dict.base.tsv` 3.7 MB + `dict.infl.tsv` 0.6 MB）。
   两个文件都提交进仓库，clone 下来就能离线构建；要更新数据就重跑脚本（会自动下载 ECDICT 到 `build/`）。
2. **查词不建 map**。两份 TSV 按词头排序，`Dictionary` 直接在原始 UTF-8 字节上二分查找（每行只记一个
   起始偏移），所以内存 ≈ 文件本身 + 每行 4 字节，约 5 MB；首次点词在后台线程加载，之后每次查词是微秒级。
3. **词形两段回退**。先查词形表（`dict.infl.tsv`，来自 ECDICT 的 `exchange` 字段，覆盖 went/mice/thought 这类
   不规则变形），再落到后缀规则（-s/-ed/-ing/-er/-est，含双写与还原 e）。原形词义 + “want 的第三人称单数”
   一行提示，点提示可跳到原形。

浮窗挂在**点击瞬间**这个词的屏幕坐标上（窗口像素，做了边界钳制，下方放不下就翻到上方）。
字幕末尾那行是不断被改写的临时结果，所以浮窗快照的是词本身，不跟随重排；只有那一行整体被挤出四行窗口时才关闭。

| 点词 | 未收录 |
| --- | --- |
| ![wordlookup](docs/screenshots/android-word-lookup.png) | ![missing](docs/screenshots/android-word-lookup-missing.png) |

数据来源：**ECDICT**（<https://github.com/skywind3000/ECDICT>，仓库协议 MIT；词条本身汇自 cdict 等公开词典，
公开分发前建议像 FFmpeg 那条一样自行核对一遍来源义务）。

## 音频播放实现

三端共用 `AudioPlayer` 接口与 `PlaybackState`，UI、状态机、错误文案完全共享，只有后端不同：

| 平台 | 实现 | 说明 |
| --- | --- | --- |
| Android | `AndroidAudioPlayer` + Media3 ExoPlayer | 前台服务、通知栏、锁屏/蓝牙媒体键、音频焦点；HLS 由 `media3-exoplayer-hls` 支持；ICY 节目名由自带的 `IcyTitleDataSource` 从流中剥离并解析 |
| 桌面 | `DesktopAudioPlayer`：JavaCV(FFmpeg) 解码 → `SourceDataLine` 输出 | 自己维护 PCM 泵、缓冲判定、断流重连（`rw_timeout` 保证暂停/停止响应） |
| iOS | `IosAudioPlayer`：AVPlayer + AVAudioSession | 主队列上采样 `timeControlStatus`/`item.status` 推导状态；Now Playing + 远程指令 |

桌面端选 FFmpeg 的原因：JVM 只有播放 PCM 的能力，没有联网流播放器；FFmpeg 每平台原生库约 20MB，
覆盖 MP3/AAC/OGG/OPUS/HLS 与 ICY 元数据，且不要求用户单独安装播放器软件。

## 已知限制

1. **桌面端**：FFmpeg 的 ICY 节目名只在连接建立时读一次，DJ 换歌后 `now_playing` 不会实时刷新；Android 端则是实时的。
2. **Android 通知栏/锁屏**：显示的是电台名与国家，不会随歌曲变化（歌名只在应用内的迷你播放器与正在播放页显示）。要改需要在换歌时重建 `MediaItem`，会打断直播流，不做。
3. **桌面端分发**：只打包构建机所在平台的原生库（FFmpeg 约 20MB + ASR 约 10MB；macOS arm64/x86_64、
   Windows、Linux 四选一），要出跨平台安装包需要在对应平台各构建一次。
4. **iOS**：`now_playing`（ICY 节目名）不受 AVPlayer 支持，界面上这一行会是空的；OGG/OPUS 电台无法播放，会提示格式不支持。
5. **iOS 当前环境**：本仓库的 iOS 侧已完成编译与链接验证，但本次开发环境没有安装 iOS 模拟器 runtime，
   未能实机跑通音频（详见下方「平台验证状态」）。
6. **部分电台无声**：目录里有大量失效源；应用会显示「电台源暂时不可用，可能已经失效」之类的提示，换一个即可。
7. **通知封面**：部分 favicon 有 301 重定向，Media3 通知可能回退默认图标；应用内 Coil 封面正常。
8. **明文 HTTP**：Android 需要 `usesCleartextTraffic`、iOS 需要 ATS 例外，否则大量 `http://` 电台无法播放。
9. **不做搜索历史、路由返回栈**：Tab 用简单状态切换；设置页目前只包含语言与关于，暂未提供主题、音质等选项。
10. 未开启 R8/混淆（`isMinifyEnabled = false`）。若开启，需要为 Media3 与 kotlinx.serialization 补充 keep 规则。
11. **`bundled` 变体首次开字幕要解压 128 MB 归档**（约 30–90 秒，视设备而定），期间界面显示"正在解压预置模型"；
    解压后把 165 MB 落在 `filesDir`，所以 APK 大 + 数据目录也大，只推荐给"不想联网下载"的用户。
12. **字幕支持 Android + 桌面，iOS 尚未接入**：两端共用 `StreamingSubtitleEngine`（PCM 消费、端点检测、
    语音/音乐门控完全一致），差异只在识别器适配和模型目录。iOS 的 `AVPlayer` 不暴露 PCM，需要另走一条路
    （详见 [docs/asr-research.md](docs/asr-research.md) §3.3）。Android 只在前台播放时运行；桌面在窗口未最小化
    且正在播放时运行。点词查义在 `commonMain`，所以桌面端随字幕一起可用。
13. **桌面端首次开字幕要下载 128 MB 压缩包**，解包后约 165 MB，存于用户数据目录；未安装模型前界面会显示
    下载按钮与进度。模型目录不随 `.app` 走，卸载应用不会自动清理。
14. **离线词典的边界**：人名、缩写、网络俚语、专有名词大概率查不到，卡片会明确说“未收录”而不是空着。
15. **英文界面下的点词查义**：UI 文案会切换为英文，但离线词典仍是 ECDICT 的英→中数据，释义本身保持中文。
    要提覆盖率只能换全量 ECDICT（+8.5 MB APK、首次加载 1.5–3 秒、常驻 30 MB+），当前取舍不划算。
16. **只认英文**：ECDICT 是英→中，所以字幕里识别出的中文词点了没反应（不是 bug）。要支持得另挂 CC-CEDICT（约 +5 MB）。
17. **许可**：桌面端 FFmpeg 来自 JavaCV 的预编译包，通常带 GPL 组件；自己使用没问题，公开分发安装包前请确认 GPL 义务
    （或换成自编译的 LGPL-only FFmpeg，或改用 LGPL 的 libVLC）。Android/iOS 不涉及该问题。

## 平台验证状态

| 能力 | Android | 桌面 | iOS |
| --- | --- | --- | --- |
| 浏览 / 搜索 / 收藏 | ✅ 模拟器实测 | ✅ 实跑 + 离屏截图 | ✅ 编译通过 |
| 中文 / English 切换（跟随系统 + 手动） | ✅ 编译 + 单元测试 | ✅ 编译 + 单元测试 | ✅ 编译通过 |
| 真正出声 | ✅ 实机模拟器播放 | ✅ PCM 峰值 16914/32767，能播 | ⚠️ 编译链接通过，未跑通运行时 |
| 缓冲 / 暂停 / 继续 / 停止 | ✅ | ✅ | ✅ 代码就绪 |
| ICY 节目名 | ✅ | ✅（仅连接时读取） | ❌ AVPlayer 不提供 |
| 后台 / 锁屏控制 | ✅ 通知栏 + 媒体键 | —（桌面无此概念） | ✅ 代码就绪（Now Playing + 远程指令） |
| 实时字幕（本地 ASR） | ✅ 模拟器实测（RTF ≈ 0.15） | ✅ 引擎 + 模型端到端实测（WAV） | ❌ 未接入 |
| 点词查义（离线词典） | ✅ 模拟器实测 | ✅ 随字幕一起可用 | ⏳ 随字幕一起可用 |

## 数据来源声明

电台目录来自 **Radio Browser**（<https://www.radio-browser.info/>），由社区维护、免费开放。
音频流由各电台自行提供，NetRadio 不存储、不转码、不分发任何音频内容。

本应用适合学习与个人收听。公开分发或商业使用前，请自行确认音乐版权与各电台的使用条款。

---

## 界面截图

| Android 发现页 | Android 日本筛选 | Android 搜索 |
| --- | --- | --- |
| ![home](docs/screenshots/android-home.png) | ![japan](docs/screenshots/android-japan.png) | ![search](docs/screenshots/android-search.png) |

| 正在播放 | 实时字幕（本地 ASR） | 收藏 |
| --- | --- | --- |
| ![nowplaying](docs/screenshots/android-nowplaying.png) | ![subtitles](docs/screenshots/android-subtitles.png) | ![favorites](docs/screenshots/android-favorites.png) |

| 点词查义（含词形提示） | 词典未收录 |
| --- | --- |
| ![wordlookup](docs/screenshots/android-word-lookup.png) | ![lookup-missing](docs/screenshots/android-word-lookup-missing.png) |

| 国家选择 |
| --- |
| ![country](docs/screenshots/android-country-sheet.png) |

| 桌面端（深色） | 桌面端正在播放（均衡器 + ICY 节目名） |
| --- | --- |
| ![desktop](docs/screenshots/desktop-dark.png) | ![desktop-playing](docs/screenshots/desktop-dark-playing.png) |
