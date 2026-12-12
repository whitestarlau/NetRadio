# NetRadio 图标

一台台式收音机的正面：珊瑚橙机箱、三条喇叭栅格开槽、奶油色刻度盘和指针、音量旋钮。
机箱就是整个图标的重心基准，四边留白对齐，没有任何一侧"挑"出去的部件。
深海军蓝底取自 App 自身的 `#0D1117`，暖奶油 + 珊瑚橙取自界面主色，
所以图标和 App 首页是同一套色。

## 视觉拆解（1024 画布）

| 元素 | 几何 | 颜色 |
| --- | --- | --- |
| 机箱 | 860 × 596，圆角 158，居中于 (512, 512) | 竖向渐变 `#FF8A63 → #EF5027` |
| 喇叭栅格 | 3 条开槽，444 × 100，间距 84 | `#0D1117`（与 App 背景同色，像真的挖空） |
| 刻度盘 | 252 × 262，圆角 46 | 奶油 `#FFF3EA`，全图最亮 = 视觉焦点 |
| 指针 + 轴心 | 斜向圆头线 + 轴心圆 | `#E2512A` |
| 音量旋钮 | r 58 圆 + r 18 圆心，与栅格底边齐平 | 奶油 + `#E2512A` |
| 底板 | 圆角 224 的方形，径向渐变 | `#182634 → #0B1015` |

- **为什么没有天线**：上一版把拉杆天线和电波弧放在右上角，内容包围盒被天线拉长，
  居中包围盒的结果就是机箱整体沉到画面下半部、右上角又悬着一串细弧——重心偏到
  (546, 511)/(560, 489) 那一侧，看起来就是"没摆正"。这一版让**机箱本身**成为唯一定位基准：
  它独占画布中心，四边留白 82 / 84、214 / 216，包围盒中心 (511, 511)；
  自适应图标里机箱 62 dp 宽、锚在 (54, 54) dp，圆形 / 圆角方 / 水滴遮罩裁掉的四角完全一致。
- **一眼可读**：三条开槽 = 喇叭，右侧亮块 + 斜指针 = 调台，圆钮 = 音量。没有多余线条，
  16 px 下仍能分出「箱体 / 栅格 / 刻度盘」。
- **主题图标**：`ic_launcher_monochrome.xml` 是同一套几何的线稿版，Android 13+
  「主题图标」由系统上色。

## 文件

```
icons/
├── netradio-icon.svg               1024 主稿（圆角底板，含渐变）
├── netradio-square.svg             1024 满幅方形（无透明、无圆角）
├── netradio-icon-mono.svg          单色线稿
├── netradio.icns                   macOS 安装包 / .app
├── netradio.ico                    Windows 安装包 / .exe
├── netradio.png                    Linux 安装包
├── netradio-1024.png               1024 预览
├── png/netradio-<n>.png            16 → 1024 全套
├── png/netradio-square-<n>.png     1024 / 512 / 180（Play、App Store、iOS AppIcon）
└── preview/                        对比图、自适应图标实机渲染
```

Android 侧由脚本直接写进 `composeApp/src/androidMain/res/`：

- `drawable/ic_launcher_foreground.xml` —— 彩色前景（含机箱渐变）
- `drawable/ic_launcher_background.xml` —— 径向渐变底
- `drawable/ic_launcher_monochrome.xml` —— 主题图标线稿
- `mipmap-anydpi-v26/ic_launcher{,_round}.xml` —— adaptive-icon 组装

## 重新生成

```bash
python3 scripts/build-icon.py
```

依赖 `rsvg-convert`、`Pillow`；macOS 上再需要 `iconutil` 生成 `.icns`。
几何和配色都集中在脚本顶部的常量里，改一个数字，全平台资产一起更新。

桌面安装包通过 `composeApp/build.gradle.kts` 的 `nativeDistributions` 使用
`icons/netradio.icns|ico|png`；iOS 侧目前还没有 `Assets.xcassets`，AppIcon 需要时
把 `icons/png/netradio-square-1024.png` 拖进 Xcode 的 AppIcon 槽位即可。
