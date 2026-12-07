# NetRadio

一个用 **Kotlin Multiplatform + Compose Multiplatform** 写的免费网络收音机。数据来自
[Radio Browser](https://www.radio-browser.info/) 社区目录（免注册、无需 API Key），Android 端支持
后台播放、通知栏媒体控制与锁屏/蓝牙媒体键。

界面为中文，暖奶油底色 + 珊瑚橙主色，支持系统深色模式。

---

## 功能

- **发现**：全球热门电台（按收听热度排序）、11 个流派筛选、国家/地区筛选（210+ 个国家，带中文名与旗帜 emoji）。
- **搜索**：名称 + 流派并行搜索，400ms 防抖，结果按热度排序，带竞态保护。
- **收藏**：本地持久化（最多 200 条），杀掉进程重启后依然存在。
- **播放（Android）**：Media3 ExoPlayer 前台服务播放，通知栏媒体控制，锁屏/蓝牙按键，音频焦点，拔耳机自动暂停，支持 HLS 与明文 HTTP 流。
- **迷你播放器 / 正在播放页**：封面、均衡器动画、状态、码率胶囊、收藏、暂停/继续、停止、错误重试。
- **桌面 / iOS**：同一套 UI 可浏览、搜索、收藏；音频播放为占位实现，点击会明确提示「暂不支持」。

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

### Android

```bash
./gradlew :composeApp:assembleDebug
adb install -r composeApp/build/outputs/apk/debug/composeApp-debug.apk
adb shell am start -n com.netradio.app/.MainActivity
```

Android 13+ 首次启动会请求通知权限（`POST_NOTIFICATIONS`）；不授权时前台服务通知不可见，但播放仍可继续。

### 桌面（JVM）

```bash
./gradlew :composeApp:run
```

默认窗口 480×920。浏览、搜索、收藏可用；点击播放会显示「桌面端音频播放将在后续版本接入」。

打包本机安装包：

```bash
./gradlew :composeApp:packageDmg     # macOS
./gradlew :composeApp:packageMsi     # Windows
./gradlew :composeApp:packageDeb     # Linux
```

### iOS

```bash
./gradlew :composeApp:compileKotlinIosSimulatorArm64
./gradlew :composeApp:linkDebugFrameworkIosSimulatorArm64
```

产物为静态 framework `ComposeApp.framework`（baseName `ComposeApp`，`isStatic = true`）。
在 Xcode 里新建 iOS App，把该 framework 链接进来，然后：

```swift
import SwiftUI
import ComposeApp

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }
    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
```

本仓库不包含 Xcode 工程；iOS 端音频播放尚未接入（后续会用 `AVPlayer`），目前点击播放显示「iOS 音频播放将在后续版本接入」。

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

3. 构建并校验：

```bash
./gradlew :composeApp:assembleRelease
cp composeApp/build/outputs/apk/release/composeApp-release.apk dist/NetRadio-0.1.0.apk

$ANDROID_HOME/build-tools/35.0.0/apksigner verify --print-certs dist/NetRadio-0.1.0.apk
$ANDROID_HOME/build-tools/35.0.0/aapt dump badging dist/NetRadio-0.1.0.apk
```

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
│       │   ├── App.kt             # 三 Tab 外壳、MiniPlayer、Sheet/Dialog 挂载
│       │   ├── AppContainer.kt    # 手动装配 + close()
│       │   ├── data/              # Station、Country、HttpClient、KeyValueStore、FavoritesStore、RadioRepository
│       │   ├── player/            # PlaybackState、AudioPlayer、UnsupportedAudioPlayer
│       │   ├── presentation/      # RadioStore（HomeUiState / SearchUiState）
│       │   └── ui/                # Formatting、AboutDialog、theme、components、screens、sheets
│       ├── androidMain/           # Application、MainActivity、AndroidKeyValueStore、AndroidAudioPlayer、PlaybackService、Manifest、res
│       ├── desktopMain/           # main.kt（Window + Preferences 存储）
│       └── iosMain/               # MainViewController.kt（ComposeUIViewController + NSUserDefaults）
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

## 已知限制

1. **桌面端与 iOS 无音频播放**：用 `UnsupportedAudioPlayer` 明确提示，不伪造成功。桌面端后续接入 VLCJ 或 Java Sound，iOS 后续接入 `AVPlayer`。
2. **部分电台无声**：目录里有大量失效源；应用会显示「电台源暂时不可用，可能已经失效」之类的提示，换一个即可。
3. **通知封面**：部分 favicon 有 301 重定向，Media3 通知可能回退默认图标；应用内 Coil 封面正常。
4. **明文 HTTP**：`usesCleartextTraffic="true"` 是必须的，大量电台只有 http 流。
5. **不做搜索历史、路由返回栈、多语言**：Tab 用简单状态切换；界面只有中文。
6. **音频格式**：ExoPlayer 支持 MP3/AAC/HLS 等常见格式，少数冷门编码会提示「格式暂不支持」。
7. 未开启 R8/混淆（`isMinifyEnabled = false`）。若开启，需要为 Media3 与 kotlinx.serialization 补充 keep 规则。

---

## 数据来源声明

电台目录来自 **Radio Browser**（<https://www.radio-browser.info/>），由社区维护、免费开放。
音频流由各电台自行提供，NetRadio 不存储、不转码、不分发任何音频内容。

本应用适合学习与个人收听。公开分发或商业使用前，请自行确认音乐版权与各电台的使用条款。

---

## 界面截图

| Android 发现页 | Android 日本筛选 | Android 搜索 |
| --- | --- | --- |
| ![home](docs/screenshots/android-home.png) | ![japan](docs/screenshots/android-japan.png) | ![search](docs/screenshots/android-search.png) |

| 正在播放 | 收藏 | 国家选择 |
| --- | --- | --- |
| ![nowplaying](docs/screenshots/android-nowplaying.png) | ![favorites](docs/screenshots/android-favorites.png) | ![country](docs/screenshots/android-country-sheet.png) |

| 桌面端（深色） | 桌面端点击播放后的提示 |
| --- | --- |
| ![desktop](docs/screenshots/desktop-dark.png) | ![desktop-unsupported](docs/screenshots/desktop-dark-unsupported.png) |
