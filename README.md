# 白云钥匙 · Android 原生版

[![下载最新构建](https://img.shields.io/badge/%E2%AC%87%20%E4%B8%8B%E8%BD%BD-%E6%9C%80%E6%96%B0%E6%9E%84%E5%BB%BA-0FB981?style=for-the-badge&logo=android&logoColor=white)](https://github.com/XaviorShen/BaiyunKeys-Android/releases/download/latest/BaiyunKeys-Android.apk)
[![Android CI](https://img.shields.io/github/actions/workflow/status/XaviorShen/BaiyunKeys-Android/android.yml?branch=main&style=for-the-badge&logo=githubactions&logoColor=white&label=Android%20CI)](https://github.com/XaviorShen/BaiyunKeys-Android/actions/workflows/android.yml)
[![License](https://img.shields.io/badge/License-MIT-blue?style=for-the-badge&logo=opensourceinitiative&logoColor=white)](LICENSE)
[![Android](https://img.shields.io/badge/Android-9%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#安装)

蓝牙门禁离线开锁，Kotlin + Jetpack Compose，无 GMS 依赖，单 APK。作者：[Xavior](https://github.com/XaviorShen)。

本项目是 [BaiyunKeys-iOS](https://github.com/YiwanGo/BaiyunKeys-iOS) 的非官方 Android 原生移植：通信协议、DES 加解密、门禁数据结构、文本 / 二维码互通格式、色板与交互均以 iOS 版为准，两端及配套网页版数据互通，导入导出可以直接搬。

> **须知**：本项目是对 iOS 版的静态复刻（协议逐函数对拍 + UI 复刻），不是官方版本，也不含任何破解能力。代码主要由 DeepSeek 生成，人工负责需求与验收。

配套网页版由 [BaiyunKeys-iOS](https://github.com/YiwanGo/BaiyunKeys-iOS) 原作者开发维护：<https://baiyunkeys-web.pages.dev/>，安卓 / iOS / 电脑浏览器都能用，一套格式互通。

> Android 用户请使用 Edge 或 Chrome 打开网页版，系统自带浏览器可能存在 Web Bluetooth 兼容问题。

## 安装

**系统要求：Android 9（API 28）及以上。**

### 直接下载

点最上面那个绿色按钮，或直接访问：

```
https://github.com/XaviorShen/BaiyunKeys-Android/releases/download/latest/BaiyunKeys-Android.apk
```

这个链接**永远指向 main 分支的最新构建**（每次推送自动重新构建并覆盖），文件名固定，不会失效。

- 想找**正式版本**：去 [Releases](../../releases) 里带 `v*` 标签的条目；
- 想找**历史构建**：去 [Actions](../../actions) 下载对应运行的 artifact（保留 14 天）。

安装时需要允许「安装未知来源应用」。APK 用**固定的 release keystore** 签名
（v1.0.2 起；在此之前是每次构建随机生成的 debug key），仅用于个人侧载，
不要拿它上架或当作正式签名分发。

### 更新到新版本

**v1.0.2 及之后的版本签名相同，可以直接覆盖安装，数据保留。** 只有从 v1.0.1 及更早版本升级时才需要卸载一次：

1. 配置页 → **导出**（文本或二维码），核对门禁齐全；
2. 卸载旧版（小米「应用双开 / 手机分身」是独立空间，要分别导出、分别卸载）；
3. 安装新 APK；
4. 配置页 → **导入**，恢复门禁。

卸载会清空应用数据：门禁用 Android Keystore 加密，密钥随卸载销毁，系统备份 / 换机助手都恢复不了。**App 内导出的文本 / 二维码是唯一可迁移的备份**；导出内容含明文 Key，等同实体钥匙，别外传。

### 应用内检测更新

App 冷启动时最多每 6 小时检查一次 GitHub 上最新的**正式 Release**（只认 `v*` 标签，滚动 `latest` 自动构建不参与版本比较），有新版本会弹窗提示。下载与安装交给系统浏览器和系统安装器，App 不内置下载器。

关于页可随时手动检查更新；可在「设置 → 联网与隐私」关闭自动检查，关闭后冷启动不再请求。

## 跑起来

JDK 21 + Android SDK 36。命令行：

```bash
./gradlew :app:assembleDebug      # 产物 app/build/outputs/apk/debug/
./gradlew :core:test              # 协议层单测，纯 JVM，不需要模拟器
./gradlew :app:lintDebug          # lint
```

Android Studio 直接打开根目录，Gradle 同步后 Run 即可。
`local.properties` 需要自己写 `sdk.dir=`（该文件不入库）。

**签名**：本地构建需要一个固定的 keystore，否则打出来的包装不进/盖不住已安装版本。
把 `baiyunkeys-release.jks` 放进 `signing/`，再写一份 `signing/keystore.properties`：

```properties
storePassword=你的密码
keyAlias=baiyunkeys
keyPassword=你的密码
```

`signing/` 已在 `.gitignore` 里；没有这份材料时本地构建会退回 debug key 方便跑通，
而 CI 上一旦缺签名材料会**直接失败**（不允许悄悄发出一个随机签名的包）。

真机要求：蓝牙（必须）、相机（实时扫码，可选）、指纹 / 面容或锁屏密码（生物识别锁屏，可选）、
通知（Android 13 起可选；小组件开锁的进度和结果靠通知回报，不给的话点了小组件没有任何显示）。

## 用法

配置 → 新增门禁，填 MAC / Key / 蓝牙名 / 一个自己认得的门禁名。回首页点中间那个大圆按钮。

**MAC 尽量填真实地址** —— Android 可以不扫描、直接按 MAC 连接门锁（iOS 拿不到 MAC，只能靠广播名，所以那边蓝牙名必填）。
门禁的 MAC 以 `00:0` 开头、后面正好是蓝牙名的 8 位尾号时，说明它是**按蓝牙名反推出来的**，不是真实地址：
握手照常可用，但没法直连。v1.2.0 起也不用再手动处理——见下面的「门锁识别」。

**门锁识别与地址学习**：线索分两档——**确定**的是广播带本系列厂商服务 UUID 的设备，**可能**的是只有 Apple 厂商数据的一般信标。有「确定」的就不看「可能」；没有「确定」且「可能」的恰好一台才尝试。名字和 MAC 都对不上时，若附近只有一台被识别为门锁的设备、而这台门禁的 MAC 又是推导值，App 会直接连它并用这条门禁的参数握手；对得上就开锁并把**真实地址记下来**，之后每次直连它。附近有多个候选时不猜，会引导去扫描面板「绑定」。只在单门锁模式下启用，快速模式不猜。设置里可关闭「把普通蓝牙信号也当作门锁线索」（默认开）。

**扫不到门锁时怎么排查**：开锁失败后，运行日志可以整份复制（「展开」旁边有「复制」）。失败原因是缺权限或
定位没开时，按钮旁边会出现「去设置」。「配置 → 打开扫描面板」能看到系统定位开关、蓝牙权限，以及附近每台设备
对当前门禁的匹配结果；被识别为门锁的设备带「门锁」角标，门锁在列表里但认不出来时，点「绑定」可以把它直接
记为这条门禁的直连地址。

### 门禁参数怎么拿

用抓包工具（Charles / Fiddler / Whistle / Reqable 之类）挂上代理，打开微信里的**「平安白云」小程序**，
进到你有权限的门禁列表页面，抓 `get_guard_list_by_phone` 这个接口的响应，里面每个门禁一条记录都能拿到：

- **蓝牙名**：广播名，形如 `BY0AABBCCDD`（`BY` + 8 位 hex + 1 位后缀）。MAC 是真实地址时选填；MAC 是按蓝牙名
  反推的值时必填
- **Key**（`productKey`）：16 ~ 32 位 hex，等同实体钥匙，别外传。抓到更长（例如 112 位 hex），
  属于加密下发的密文，需配套 SM2 私钥才能解回明文
- **MAC**：尽量填真实地址（接口里的 `macNum`）。握手只用后 4 字节，但真实地址还能让 App 不扫描直接连。
  抓包里拿不到 MAC 也不用编：留空，在扫描面板里绑定门锁

## 功能

除与 iOS 版一致的单门锁 / 快速模式、失败自动重试、扫描超时、开锁记录与运行日志外，Android 版还提供：

- **快捷入口**：快捷设置磁贴、桌面小组件，以及长按图标的静态快捷方式（深链见下）。
- **后台无头开锁**：前台服务完成握手，进度与结果用通知回报，不开界面。
- **生物识别锁屏**：冷启动验证指纹 / 3D 人脸，没有就退回锁屏密码。
- **扫码导入**：相机实时扫码（CameraX + ZXing），也可从相册选图；全部本地解码，不需要 Google 服务。
- **门锁识别与地址学习**：见「用法」。
- **长辈模式**：首页标题长按 3 秒切换，隐藏配置 Tab、门禁选择器、日志与记录。
- **本地加密存储**：门禁用 Android Keystore（AES-256-GCM）加密落盘。

## URL scheme

App 注册了 `baiyunkeys://` scheme，两种格式：

- `baiyunkeys://unlock` —— 开当前默认门禁
- `baiyunkeys://unlock?door=<门禁 id>` —— 开指定门禁
- `baiyunkeys://unlock?quick=1` —— 快速模式（扫到哪个已知门禁就开哪个）

`门禁 id` 是本机生成，只在本机可用。配置页每条门禁的「链接」按钮直接复制这条 URL，
可以贴到 NFC 标签、桌面书签或自动化工具里。

## 权限与隐私

| 权限 | 用途 |
|---|---|
| 蓝牙 / 蓝牙扫描 / 蓝牙连接 | 连接门锁（按系统版本分支） |
| **精确定位** | Android 12 之前，系统强制要求 BLE 扫描必须有定位权限**且定位开关打开**，否则静默扫不到任何设备。App 只读「定位是否开启」这一个布尔值，**不获取任何坐标**。按真实 MAC 直连不走扫描，因此**不需要它**：库里全是真实 MAC 门禁时，App 冷启动不会申请定位权限 |
| 相机 | 仅拍照扫码使用；进入扫码界面时才申请（从相册选图不需要相机） |
| 生物识别 | 冷启动锁屏 |
| 前台服务 | 后台无头开锁 |
| 通知 | 后台开锁的进度与结果回报 |
| **网络（INTERNET）** | 用于检测 GitHub 新版本，以及你主动使用的联网功能。普通权限，安装时自动授予，不会弹运行时授权框；首次启动会说明一次用途 |

**扫码与相册权限**

- 「扫码导入」使用相机实时扫描，只在进入扫码界面时申请相机权限；不进入扫码界面不会申请。
- 「从相册选图」使用系统照片选择器，不需要相册或存储权限，App 只能读取你主动选中的那一张图片。
- 相机权限与相册选图相互独立：拒绝相机权限后，仍可从相册选图或粘贴文本；相册选图也不会触发相机权限申请。

网络方面：除检测更新和你主动使用的联网功能外，其余全部本地离线，不会在后台静默上传门禁数据。

| 场景 | 请求 | 携带的信息 | 能不能关 |
|---|---|---|---|
| **检测更新**（冷启动 6h 一次 / 关于页手动） | `api.github.com` 查最新正式 Release | IP、User-Agent；无账号、无 cookie、无门禁数据 | ✅ 设置 → 联网与隐私 → 关闭「检查更新」，冷启动零请求（手动检查仍会发一次） |

- 关掉「检查更新」后，App 冷启动不再产生任何网络请求；关于页仍可手动检查（那是你主动要的）。
- 门禁数据用 Keystore 加密后存在应用私有目录，**不上传**；更新检查也不会读取任何本地数据。
- GitHub 在国内经常连不上，此时表现为「请求超时」，不影响任何离线功能。

**本仓库不包含任何真实门禁凭据**，示例中的 MAC / Key 均为占位值。

## 已知限制

- **Android 14+ 缺少「附近设备」权限时，桌面小组件的无头开锁会崩溃**：实测 Android 17 撤销蓝牙权限后点小组件「开锁」，`UnlockForegroundService` 未调用 `startForeground()` 即返回，系统抛出 `ForegroundServiceDidNotStartInTimeException`，App 进程退出。待修复。
- **未配置门禁时，小组件的结果通知不会留在通知栏**：点「开锁」后前台服务被拉起，但结果通知随即被系统随前台服务取消；配置门禁后的通知回报待复测。
- **广播带本系列厂商服务 UUID 的「确定」门锁尚无真机样本**；弱线索（「可能是门锁」）的标签与开关已验证，但弱线索是否实际命中过真实门锁尚未验证。
- **从相册选图已验证，实时相机扫出二维码仍未验证**：相册选图与二维码解码已在 Xiaomi（Android 17）真机验证；相机权限申请与预览链路已验证，完整用相机扫出二维码并导入尚未完成。
- **其它厂商的 2D / 3D 人脸未逐台实测**：本机的指纹与设备密码入口已在 Xiaomi（Android 17）验证。

## 许可与声明

- **许可**：本项目以 [MIT](LICENSE) 发布；上游 [BaiyunKeys-iOS](https://github.com/YiwanGo/BaiyunKeys-iOS) 采用 MIT 许可（Copyright (c) 2026 YiwanGo），其版权声明与许可声明保留在 [LICENSE](LICENSE) 中。
- **非官方**：本项目是个人维护的非官方 Android 移植，与「白云钥匙」「平安白云」等名称、标识的权利人无隶属、合作或背书关系。
- **用途与责任**：请只在你本人已获授权、有权进入的门禁上使用，并遵守当地法律与场所规定。本项目只做凭据的本机离线复用，不含破解、绕过鉴权或窃取密钥的功能；因使用产生的风险与责任由使用者自行承担。
- **无担保**：软件按「原样」（AS IS）提供，不附带任何明示或默示担保。
- **数据**：门禁数据以 Android Keystore 加密存放于应用私有目录，不上传服务器；除检测更新与你主动使用的联网功能外，其余功能均在本地离线完成。
- **权利通知**：如权利人认为本仓库内容侵权，可通过 GitHub 官方的 [DMCA Takedown 流程](https://docs.github.com/site-policy/content-removal-policies/dmca-takedown-policy) 提交；核实后维护者会尽快删除或修改相关内容，也愿意配合上游作者或相关权利人提出的调整、改名或下架要求。

## 第三方组件

| 组件 | 用途 | 许可 |
|---|---|---|
| [BouncyCastle](https://www.bouncycastle.org/)（lightweight API） | SM2 / RSA / DES | Bouncy Castle License（MIT 风格） |
| [OkHttp](https://square.github.io/okhttp/) | 官方接口 HTTP | Apache-2.0 |
| [ZXing core](https://github.com/zxing/zxing) | 二维码生成与解码 | Apache-2.0 |
| AndroidX / Jetpack Compose / CameraX / Glance / Biometric | UI、相机、小组件、生物识别 | Apache-2.0 |

## 致谢

- [**BaiyunKeys-iOS**](https://github.com/YiwanGo/BaiyunKeys-iOS) —— 本项目的方案来源与协议事实源，
  Android 版的协议、数据结构与交互均以其为基准移植。感谢作者以 MIT 许可开放。
- **[DeepSeek](https://www.deepseek.com/)** —— 本项目的代码实现（协议移植、UI、单元测试、CI 与文档）由 DeepSeek 完成。

## License

[MIT](LICENSE)
