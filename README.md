# SF Next（SimpleFetchDroid Next）

> 本分支为 SF Next 路线：**全套 UI 由 Jetpack Compose + Mochi Compose 实现**，不再使用主线旧 View UI。
>
> - **独立包名**：`cn.b4qaq.simplefetchdroid.next`（可与正式版共存安装），应用名「SF Next」
> - **版本**：1.5.230-sfnext-full（versionCode 237，R8 压缩版）
> - **整体布局（与 SF 主线一致）**：底部 4 个 Tab「首页 / 请求&日志 / 账号 / 设置」，每个 Tab 独立子页栈；首页只保留 Hero 连接卡片、绑定卡片、提示、最近应用与 6 张功能区卡片（不在首页铺开全部应用列表），开发者工具（file_drop / ws_bridge）收拢在「设备上应用同步器」子页，请求与日志归入「请求&日志」Tab，账号网页归入「账号」Tab，不再一页铺开所有功能
> - **业务层**：与主线完全一致（BLE + SPP 双传输、Canopus、file_drop v2、ws_bridge、通知同步、应用/表盘管理、Eclipse/Eternal 同步器）
> - **连接管理**：`NextLinkManager` 单例替代旧 MainActivity 的连接/扫描/自动重连职能；保活与通知转发服务自动识别 Next 会话
> - **页面**：主页 / 连接设备（扫描 + 配对 + AuthKey 录入）/ 设备信息 / 应用与表盘 / 安装资源 / 文件投送 / WS 上屏 / 通知同步 / Eclipse / Eternal / 日志 / 设置（外观 / 传输方式 / 多设备 / 自动重连 / 开发者模式）
> - Eclipse / Eternal 同步器直接复用 1.5.213 原实现（会话/消息/模型提供商/提示词/文件/备份恢复全部保留），Next 会话通过 `MainActivity` 静态访问器兼容
> - 设置中的重连间隔 / 重连次数上限 / 安装分片发送延迟均为手动输入（与 SF 1.5.213 一致）；账号页为全屏内置浏览器并实时同步 URL 且顶栏防状态栏遮挡；连接设备页展示系统已配对设备、进入即扫描并实时刷新、支持手动输入 MAC 与对话框录入 AuthKey；各二级页面左上角带返回键且隐藏底部栏、进出带滑入淡出动效；应用桥接为独立页面并逐项显示桥接按钮；快速绑定 MingChengAPI 按主线流程发送 GET_DEVICEINFO / GET_APIKEY 并支持「一键绑定」（拼接 /bind 链接在账号页打开）与「前往用户中心进行绑定」；AuthKey 提取器支持网页文件选择弹窗；主页「最近桥接应用」可点击重连；请求&日志随新请求实时刷新；通知同步应用开关即时生效；管理设备应用/表盘与请求&日志的切换改为选项；安装资源支持先添加队列、调整顺序、单选目标设备与主线同款黑底日志窗；电量结果缓存到会话条目，切页返回不丢失；Eclipse / Eternal 同步器消息与桥接状态已完整路由；底部栏改用 Mochi 官方 `MochiTabBar` 融球胶囊（纯色模式），底栏背后透明无黑屏遮挡、内容可透过，窗口底色随主题同步以消除深色模式白条与切页白闪，各页保存 `LazyListState` 使二级页返回保留原滚动位置；自动桥接最近应用按主线完整实现（最近应用持久化目标 + 8 秒冷却 + 已桥接刷新重连 + Eternal 天气应用上线自动同步）；AuthKey 提取器按主线走自带文件选择器并直接定位 `/storage/emulated/0/Download/wearablelog/`，回传剪贴板 AuthKey 后确认连接；设备信息页去掉产品与 IMEI、新增 AuthKey（默认遮蔽点击显示），所有字段长按复制并附小字提示；主页设备名称等行尾文本改用 `value` 避免标题被截断；首页/请求&日志/设置页底部改为透明留白消除空白卡片；全部日志页（请求&日志、运行日志、文件投送、WS 上屏、安装日志窗）改用 Mochi 官方 `MochiLogView`；全部对话框（AuthKey 录入、手动 MAC、剪贴板确认、快速绑定）改用 Mochi 官方 `MochiDialog`；账号页 WebView 全局保活，切 Tab 不刷新、仅右上角刷新按钮或主动跳转时加载；二级页打开/返回转场改为 Material 3 水平共享轴（进入 `smooth(460)` + 36.dp 位移，返回 `smooth(180)` 更快）；启用 R8 全模式与资源压缩显著减小安装后包体；主页状态/设备名称与设备信息页长字段改用全宽键值行完整显示不截断；修复快速绑定弹窗点击「已准备开始」被自动关闭的问题；请求&日志页按主线显示绿色 `[成功]` 徽标并可点击请求记录查看详情/复制链接；扫描页已保存 AuthKey 的设备置顶显示；设备日志页新增「读取闪退日志」「读取本应用日志」；应用桥接页改为直接显示 `MochiDownloadButton` 连接/断开按钮在快应用名称右侧（保留按钮内加载态，不再折叠展开）

### v1.5.230 更新
- 平板端账号页显示异常修复 + 平板 UI 适配：① WebView 启用宽视口 + 概览模式并锁定 textZoom，平板系统字体缩放不再撑破网页布局；② 保活 WebView 在平板旋转 / 窗口尺寸变化后残留 `scrollX` 会把网页整体平移出视口（表现为内容偏到屏幕一侧、另一侧空白），宽度变化时自动归零水平滚动；③ 平板（最小屏宽 ≥600dp）账号页整体限宽 760dp 居中，超宽屏上网页正常渲染不再拉伸

### v1.5.229 更新
- 彻底移除预测性返回相关内容：删除设置页开关、手势跟手预览渲染、提交飞出动画与 Prefs 存储，返回键恢复标准行为（立即退页，共享轴转场不变）
- 快速绑定弹窗偏移根治：弃用 MochiDialog 壳改用自绘弹窗（Compose 标准 Dialog），不读取任何 IME insets 且窗口固定 `SOFT_INPUT_ADJUST_NOTHING`，输入法在任何窗口唤起后状态残留也不会再使弹窗偏移，外观保持 Mochi 风格（圆角卡片 / 主题按钮 / 结果列表）

### v1.5.228 更新
- 预测性返回闪回修复：手势 graphicsLayer 从 AnimatedContent 整体改为仅作用于手势记录的那一页；提交返回后该页以 200ms 动画从松手位置继续飞出屏幕，不再出现「闪回原页画面一会才返回」
- 新增「预测性返回」设置开关（设置页，默认开启；关闭后返回立即退页无跟手预览）
- Android 10 及以下对话框随输入法上升：对话框窗口强制 `SOFT_INPUT_ADJUST_RESIZE`（低版本 Dialog 窗口默认不缩放、Compose 拿不到 IME insets），AuthKey 输入 / 手动 MAC 对话框接入
- 安卓 7.1 无法扫描设备诊断：扫描页新增「位置信息已关闭」（点按跳系统设置，Android 11 及以下 BLE 扫描需开启位置信息）、「缺少定位权限」（点按重新申请）、「扫描异常」提示三行

### v1.5.227 更新
- 预测性返回手势期间在当前页下方渲染返回目标页（iOS 侧推预览）：目标页初始缩小并压暗、随手势进度放大提亮，松手提交后正常退页；账号页常驻 WebView 不重复组合故跳过预览
- 账号页右上角改「更多」弹出菜单：刷新 / 在浏览器中打开此页面 / 隐藏（显示）底部栏，替代原开关与刷新按钮
- 快速绑定弹窗偏移修复：MochiDialog 偏移按 foundation `imeAnimationTarget` 在调用方组合计算，输入法在其他窗口唤起后跳转页面再返回时 Activity 窗口客户端 insets 状态残留；现收起输入法时强制窗口属性变化触发 relayout 使系统重发最新 insets，并兜底反射将 Compose 记录的 `imeAnimationTarget` 归零；「获取 AuthKey（教程）」在输入法展开时先收起并延迟 160ms 再启动教程页，避免 Activity 在隐藏完成前被暂停

### v1.5.226 更新

- 连接设备页已保存 AuthKey 的设备长按弹出官方 `MochiContextMenu`，支持「更改 AuthKey」「移除设备」，并附小字提示「长按可修改AuthKey或移除设备」
- 彻底修复输入法弹出后快速绑定弹窗偏移：AuthKey 对话框关闭前针对 Dialog 窗口 token 收起输入法，`NextIme.hide` 通过 `WindowInsetsController` 隐藏 IME 并强制 `requestApplyInsets()` 归零 `imeAnimationTarget`；从 WebActivity 返回时同步重发 insets 并让常驻账号 WebView 重新布局、派发 resize，修复账号页侧边栏错位
- Eclipse / Eternal 同步器进入与返回改用 Mochi `IosPush` 参数的 iOS 侧推转场（全幅推入 + 底层 30% 视差压暗）
- 启用系统预测性返回（`enableOnBackInvokedCallback`），返回手势期间页面跟手位移与缩放预览

### v1.5.225 更新

- 修复弹出过输入法后快速绑定对话框偏移：新增 `NextIme.hide` 同时针对当前焦点窗口与 Activity 窗口收起输入法，并在任意页面切换及打开快速绑定弹窗前调用，清除残留 IME insets
- 修复设备日志页手环日志为空：`NextLinkManager.log` 同步持久化到 `BandLogger`，与主线一致，设备日志页可直接读取到连接 / 会话 / 认证 / 桥接等记录
- AuthKey 教程 / 提取器改回调用主线原生 `WebActivity`（`EXTRA_URL` + `EXTRA_DONE_ASSET=authkey_extractor.html`），回传 `EXTRA_AUTHKEY` 后弹出确认框，避免 Compose 层导致 WebView 灰化模糊
- 管理设备应用/表盘页的「表盘 / 应用 / 模块」切换改用官方 `MochiSegmentedControl` 分段选择器
- 设备上应用同步器页的 Eclipse / Eternal 同步器项新增小字「将以兼容模式运行」

### v1.5.224 更新

- 底部栏整体上移 14.dp，各根页底部留白同步增加以避免最后一项被遮挡
- 修复 AuthKey 教程 / 提取器灰化模糊与账号页局部显示异常：WebView 页面不再被全屏离屏背景录制捕获，仅非 WebView 根 Tab 启用毛玻璃采样；内置教程 WebView 补齐主线同款 Chrome UA 与视口设置
- 修复「跳过」与「已完成，并隐藏该选项」不即时生效：主页入口隐藏状态改为 Compose 状态同步，点击后立即从主页移除
- 修复一键绑定未跳转到 /bind 绑定页：不再依赖账号页是否曾被打开，常驻 WebView 已存在时直接加载目标地址，尚未创建时由首次组合加载；相同地址不重复刷新

### v1.5.223 更新

- 应用桥接页改为老版本样式：连接按钮直接位于快应用名称右侧，按钮内 `MochiDownloadButton` 加载态保留
- 设置页新增「快速绑定MingChengAPI账号」入口；首弹窗新增「跳过」（隐藏主页入口，设置页仍可再次进入），并按当前已桥接快应用初始化来源描述；「一键绑定 / 前往用户中心」统一复用账号 Tab 常驻 WebView
- 账号页点击「我已完成」弹出「是否已完成账号绑定？」确认框：已完成（隐藏主页入口）/ 未完成并继续 / 忽略；左上角返回键改为返回上一网页，无网页历史则返回首页
- 底部栏启用 Mochi `Frosted` 毛玻璃材质并录制页面背景
- 修复意外断开后自动重连未生效（断开时保留待重连条目），主页显示「连接因未知原因而断开，将在 X 秒后尝试第 Y 次重连」倒计时；主页设备卡片显示最新正在桥接的应用（无则不显示）
- 设备日志页：读取闪退/应用日志直接替换原手环日志栏，新增「分享日志文件」「保存日志」
- 通知同步页新增「一键全选所有应用」「移除所有应用」及搜索框
- 设置底部新增关于页：列出所有使用的开源项目与网址、查看本应用开源仓库按钮、作者署名「小周」；开发者模式移入关于页（连续点击作者署名 7 次解锁）
- AuthKey 提取器改全屏并将操作按钮固定于底部；输入框关闭时主动收起输入法，修复后续快速绑定弹窗偏上；附近设备按首次搜索到设备的先后顺序排序

---

# SimpleFetchDroid

将 [SimpleFetch](https://github.com/B4QAQ/SimpleFetch-AstroBoxV2-Plugins)（AstroBox V2 插件）移植为**独立安卓 APK**：不依赖 AstroBox 宿主，独立实现小米手环/手表的 BLE 连接、V5 协议栈认证、快应用互联与 SF HTTP 代理，让不支持 `@system.fetch` 的快应用通过手机网络联网。

- 当前版本：**v1.5.10**（versionCode 17）
- 应用开源仓库：<https://github.com/xizoia/SimpleFetch-Android-app-SimpleFetchDroid>
- 协议文档：<https://docs.b4qaq.cn/docs/simplefetch/>

---

## SF Next 分支（Compose + Mochi UI 路线）

> 本分支 `sf-next` 为**UI 路线实验分支**。`main` 分支保持原路线：手写 `build.sh` 构建、纯 Java View + XML、无 AndroidX 依赖，功能持续迭代，不受本分支影响。

- 技术栈：Gradle 8.14.3 + AGP 8.13.2 + Kotlin 2.3.21 + Jetpack Compose（BOM 2026.12.00）+ [mochi-compose 0.6.6](https://github.com/feice11/mochi-compose)（iOS 风格动效、G2 连续曲率圆角、AGSL 液态玻璃），compileSdk 36 / minSdk 24。
- 业务层**零改动**：`ble / device / frame / proto / canopus / eclipse / sf / install / service / store` 等纯 Java 包原样纳入，与 `main` 分支完全一致。
- UI 双路线共存：launcher 为 Compose 主页 `ui.compose.NextMainActivity`（Mochi 风格试点，展示连接状态 / 电量 / 快捷入口），完整功能页（旧 View UI）全部保留，从主页「连接设备 / 完整功能」进入。
- 构建：`./gradlew assembleDebug`（需 JDK 17+、Android SDK platform 36）。

---

## 一、使用的开源项目

本项目**运行时零第三方依赖**——所有协议（protobuf 编解码、V2 帧、V5 认证、AES-CCM/CTR、HMAC/kdf 等）均为**纯 Java 手写实现**，仅依赖 Android 平台框架（AOSP）。下列开源项目是**设计思路与协议实现的参考来源**（移植 / 对拍验证），并非编译期或运行期依赖：

| 开源项目 | 在本项目中的用途 | 许可证 | 地址 |
|---|---|---|---|
| **SimpleFetch**（B4QAQ） | SF 协议（握手/心跳/请求响应/SSE/下载）的设计来源，也是本应用桥接逻辑的直接移植对象（原 Rust 插件） | — | <https://github.com/B4QAQ/SimpleFetch-AstroBoxV2-Plugins> |
| **AstroBox V2 / AstroBox-NG** | V5 协议核心参考：`auth.rs`（AuthAppVerify / AuthDeviceVerify / kdf_miwear）、`thirdparty_app.rs`（快应用上下线 `basic_info` / `SyncPhoneAppStatus`） | — | <https://github.com/AstroBox-NG> |
| **Gadgetbridge** | BLE 协议栈与认证实现参考：`XiaomiBleProtocolV2`（Service `0xFE95` / 特征 `0x5e`·`0x5f`）、`XiaomiSppPacketV2`（A5A5 帧 + CRC16/ARC）、`XiaomiAuthService`、`computeAuthStep3Hmac` 等 | AGPLv3 | <https://github.com/Freeyourgadget/Gadgetbridge> |
| **Android Open Source Project (AOSP)** | Android 平台基础：蓝牙/BLE（`BluetoothDevice`/`BluetoothGatt`）、通知与前台服务、UI 组件、JSON（`org.json`） | Apache-2.0 | <https://source.android.com> |

> **合规提示**：Gadgetbridge 为 AGPLv3。本项目协议部分参考了其实现并通过交叉验证，但若你**分发（含修改后分发）**本应用，请留意 AGPLv3 的「衍生作品须以相同许可证开源」要求。

构建阶段使用的工具来自 **Android SDK `build-tools`**（`aapt2`、`d8`、`zipalign`、`apksigner`），属于编译工具链、非运行时依赖。

---

## 二、如何继续开发

### 1. 环境准备

| 工具 | 版本要求 | 说明 |
|---|---|---|
| JDK | 11+ | 仅用于 `javac` 编译（源码按 `-source 8 -target 8` 编译） |
| Android SDK | `build-tools/34.0.0` + `platforms/android-35` | 构建脚本写死这两个路径（`build.sh` 顶部 `SDK`/`BT`/`PLATFORM` 变量可改） |
| `adb` | 任意 | 安装 / 抓日志（可选） |

设置环境变量：

```bash
export ANDROID_HOME=/opt/android-sdk   # 指向你的 Android SDK 根目录
```

### 2. 获取代码

```bash
git clone https://github.com/xizoia/SimpleFetch-Android-app-SimpleFetchDroid.git
# 或解压 SimpleFetchDroid-src.zip
```

### 3. 构建

不使用 Gradle，直接用 Android 官方工具链手动构建：

```bash
cd SimpleFetchDroid
ANDROID_HOME=/opt/android-sdk ./build.sh
```

构建流程（`build.sh` 内部 7 步）：

```
aapt2 compile 资源
  → aapt2 link（生成 resources.apk + R.java，注入 versionCode/versionName）
    → 生成 BuildConfig.java
      → javac 编译（源码 8 + R.java + BuildConfig）
        → d8 打包 dex → zipalign 对齐 → apksigner 签名（debug 自签）
```

产物：`SimpleFetchDroid.apk`（debug 签名，可直接 `adb install`）。

> **版本号三处必须同步**（否则 `AndroidManifest` 的 `versionCode` 优先生效，导致覆盖安装失败）：
> 1. `app/src/main/AndroidManifest.xml` 的 `android:versionCode` / `android:versionName`
> 2. `build.sh` 里 `--version-code` / `--version-name`
> 3. `build.sh` 内联生成的 `BuildConfig.VERSION_CODE` / `VERSION_NAME`

### 4. 工程结构

```
app/src/main/
├── AndroidManifest.xml
├── java/cn/b4qaq/simplefetchdroid/
│   ├── ble/BleClient.java        # BLE 连接 / GATT / 特征读写 / 分块发送队列 / 设备信息(电量)读取
│   ├── frame/V2Frame.java        # SPP V2 帧编解码（A5A5 + CRC-16/ARC）
│   ├── proto/ProtoWriter.java    # protobuf wire 编码器（手写，零依赖）
│   ├── proto/ProtoReader.java    # protobuf wire 解析器
│   ├── proto/Wear.java           # WearPacket / Auth / ThirdpartyApp 等业务消息
│   ├── crypto/CryptoUtil.java    # HMAC / kdf_miwear(HKDF) / AES-CCM / AES-CTR
│   ├── device/DeviceSession.java # 会话状态机：认证 → 业务分发 → 应用上下线
│   ├── sf/SfBridge.java          # SF 协议状态机（握手/心跳/请求/SSE/下载/关闭）
│   ├── sf/HttpAgent.java         # HTTP 代理执行器（含 SSE 流式解析）
│   ├── store/Prefs.java          # AuthKey / 上次设备 / 最近应用 / 统计持久化
│   ├── service/KeepAliveService.java # 前台保活服务（通知 + WakeLock + 自检）
│   └── ui/
│       ├── MainActivity.java     # 主界面（连接流程 / 桥接管理 / 应用上线重连）
│       └── AboutActivity.java    # 关于大页面（开源项目列表 + 跳转源码）
└── res/
    ├── layout/  activity_main.xml · activity_about.xml
    ├── values/  strings.xml · colors.xml · styles.xml   （浅色色板）
    ├── values-night/  colors.xml · styles.xml            （深色色板，跟随系统）
    ├── drawable/  btn_*/card_bg*/chip_bg/log_bg（HyperOS 风格 shape）
    └── mipmap-*  ic_launcher（自适应图标，蓝渐变 + 白链环）
```

### 5. 常见二次开发位置

| 想改什么 | 改哪里 |
|---|---|
| UI 文案 / 颜色 / 深浅主题 | `res/values/strings.xml`、`res/values*/colors.xml`、`res/values*/styles.xml` |
| 界面布局 | `res/layout/activity_main.xml`、`activity_about.xml` |
| 按钮样式（圆角/毛玻璃） | `res/drawable/btn_*`、`card_bg*` |
| 连接 / 认证流程 | `device/DeviceSession.java` + `crypto/CryptoUtil.java` |
| BLE 收发 / MTU / 设备信息 | `ble/BleClient.java` |
| 快应用桥接逻辑（握手/SSE/代理） | `sf/SfBridge.java`、`sf/HttpAgent.java` |
| 应用「再次上线」自动断开重连 | `MainActivity.onAppOnline()`（含 8 秒冷却窗口） |
| 后台保活 / 通知栏统计 | `service/KeepAliveService.java` |
| 持久化数据 | `store/Prefs.java` |
| 新增协议消息类型 | `proto/Wear.java`（消息体）→ `device/DeviceSession.java`（分发） |
| 新增支持设备 | `ble/BleClient.java` 的 Service/特征 UUID 与分帧逻辑 |

**调试技巧**
- 编译报错会写入 `build/javac.log`（`build.sh` 第 4 步）；`find build/obj -name '*.class'` 确认是否产出 `.class`。
- 验证产物：`aapt2 dump badging SimpleFetchDroid.apk` 看版本号与入口；`dexdump classes.dex | grep 方法名` 确认关键方法已打进 dex；`apksigner verify --print-certs SimpleFetchDroid.apk` 验签。
- App 运行日志显示在界面「日志区」，关键事件（连接/认证/握手/上线重连）都会打印，比 `logcat` 更聚焦。
- **设备信息读取走独立 GATT 通道**（Battery `0x180F`），与桥接通道（`0xFE95`）严格串行、互不干扰——新增设备相关功能时务必保持这条隔离，避免影响桥接稳定性。

### 6. 进一步可做的方向

- 补齐更多设备信息（序列号 / 系统版本走 Device Information Service `0x180A`，已在早期版本验证可用，可按需恢复）。
- 接入更多快应用协议字段（参照 `proto/Wear.java` 的 `WearPacket` 类型枚举）。
- 把手动 `build.sh` 迁移到 Gradle（如需 IDE 调试更顺手）。
- 替换 debug 签名为正式签名，发布到应用商店（注意 AGPLv3 合规，见上文）。

---

## 三、功能

- **BLE 连接**：连接小米 V2/V5 协议设备（Service `0xFE95`，特征 `0x5e`/`0x5f`），支持已配对设备直连、自动重连、MTU 协商
- **V5 认证**：完整实现 `AuthVerify → kdf_miwear → AuthAppConfirm` 流程（AuthKey 认证）
- **快应用管理**：获取安装列表、启动指定快应用、上下线状态同步
- **SF 协议桥接**：完整移植 SimpleFetch 插件状态机
  - 普通请求代理（GET/POST/PUT/DELETE...）
  - SSE 流式响应（`SF_SSE_EVENT` / `SF_SSE_END`）
  - 大文件下载分片（base64 8KB 分片）、大响应分片（base64 12KB 分片）
  - 心跳保活（PING/PONG，30 秒超时自动断开）
  - 握手超时、主动/被动断开（`SF_CLOSE_BRIDGE`）
  - **应用再次上线自动重连**：已桥接快应用再次上线即「断开 → 等 3 秒 → 连接」，含 8 秒冷却防自触发死循环
- **后台保活**：前台服务 + 唤醒锁，退出界面/熄屏仍处理请求；通知栏显示设备名与总请求/成功/失败统计
- **设备信息**：连接后读取设备名称 / 电量（标准 GATT，独立于桥接通道）
- **最近应用**：记录最近 4 个成功桥接的应用，点击可重连
- **关于页**：列出使用的开源项目，并跳转本项目源码仓库

## 四、安装与使用

```
adb install SimpleFetchDroid.apk
```

要求 **Android 8.0+**，设备支持小米 V2 SPP 协议（小米手环 9 / Watch S 系列 / Redmi Watch 4 等新一代机型）。

使用步骤：
1. 手机安装「小米运动健康」并绑定手表 → 设备详情 → 开发者选项 → 获取 **AuthKey**（32 位十六进制）。
2. 打开本 App，从「已配对设备」选择手表，粘贴 AuthKey 连接。
3. 认证成功自动拉取快应用列表，点击某应用的「连接」即启动该快应用并握手；之后其网络请求经本 App 代理。

## 五、协议实现对照

| 层 | 实现 | 参考来源 |
|---|---|---|
| BLE GATT | Service `0xFE95`，RX `0x005e`（notify）、TX `0x005f`（write），MTU 512 | Gadgetbridge `XiaomiBleProtocolV2` |
| SPP V2 帧 | `A5 A5 + type + seq + len(LE16) + CRC16/ARC(LE16)` | Gadgetbridge `XiaomiSppPacketV2` |
| V5 认证 | `AuthAppVerify → AuthDeviceVerify → kdf_miwear(HKDF) → AuthAppConfirm(CCM)` | AstroBox-NG-Module-Core `auth.rs` |
| 数据加密 | AES-128-CTR，密钥即 IV；认证消息走明文信道 | Gadgetbridge `XiaomiAuthService` |
| 快应用互联 | `WearPacket(type=20) → MessageContent{basic_info, content}` | AstroBox-NG-Module-Core `thirdparty_app.rs` |
| SF 协议 | 15 种 `SF_` 消息，握手/心跳/请求响应/SSE/下载/关闭 | SimpleFetch 插件 `event_handler.rs` |

核心算法已交叉验证：CRC-16/ARC（`"123456789" → 0xBB3D`）、kdf_miwear（与 `computeAuthStep3Hmac` 对拍）、AES-CCM（RFC 3610 Vector #1）、protobuf wire（构建/解析 roundtrip）。

## 六、已知限制

- 仅支持 V2 SPP 帧协议设备（老款 V1 协议未实现）。
- AuthKey 需从小米运动健康获取，每台设备一个。
- 连接稳定性依赖手表未被「小米运动健康」后台抢连；建议把本 App 加入电池优化白名单。



## 七、致谢

- [SimpleFetch](https://github.com/B4QAQ/SimpleFetch-AstroBoxV2-Plugins)（B4QAQ）— SF 协议设计与原插件实现
- [AstroBox](https://github.com/AstroBox-NG) — V5 协议核心参考
- [Gadgetbridge](https://github.com/Freeyourgadget/Gadgetbridge) — BLE 协议与认证实现参考（AGPLv3）

本项目的协议实现参考上述开源项目，**仅供学习研究使用**。
