# iOS 版计划

做法：**Kotlin Multiplatform + Compose Multiplatform**。现有的安卓代码都是 Kotlin 写的，界面库 miuix 本身就支持 iOS，所以大部分代码可以安卓、iOS 共用，只有地图、相机、定位、文字识别这些和手机系统打交道的部分要给 iOS 另写一份。

## 进度

| 步骤 | 内容 | 状态 |
|---|---|---|
| 1 | 共享模块 `shared/`：地址解析、常送地址库、路线规划、天气、扫码对准、核对规则、OCR 后处理（阅读顺序、收件人区域放大再认） | ✅ 完成；安卓已改用它；测试在电脑和 iPhone 模拟器（GitHub Actions）上都跑 |
| 2 | 数据：快件表和常送地址表（Room 多平台版，安卓仍是原来的 courier.db，表结构不变）、设置（安卓 SharedPreferences / iOS NSUserDefaults）、备份恢复和自动快照（okio + kotlinx-serialization，格式和旧版一样） | ✅ 完成；zip 打包解包目前只有安卓版，iOS 的放到第 4 步 |
| 3 | 界面：全部页面和整体导航搬进共享模块 `sharedUi`（Compose Multiplatform + miuix） | ✅ 完成：首页、登记、扫码（含连续扫码）、详情、路线、地图选点、我的、设置、引导、高德 Key 教程、签收都在共享模块；业务逻辑 CourierCore 已搬；和系统打交道的部分抽成接口由各平台实现：平台动作（提示、分享、拨号、导航、网址、提示音、震动、剪贴板）、平台界面（相机预览扫码、相册选图、扫二维码、权限、备份文件、地图）、定位与路线、面单识别。安卓只剩入口、这些接口的安卓实现、捐赠页和应用内更新 |
| 4 | iOS 专用部分：按第 3 步的接口给 iOS 写实现（`sharedUi/src/iosMain`） | ✅ Kotlin 部分完成，在 Linux 上按 iOS 编译通过：提示条、分享、拨号、高德导航（App 优先、没装开网页版）、提示音、触感、剪贴板；相机预览扫码和拍照（AVFoundation，系统自带条码识别）、扫二维码、相册选图（PHPicker）、相机 / 定位权限；面单识别（Apple Vision 中文 + 条码，接共享的收件人区域放大再认和阅读顺序）；备份导出 / 恢复（共用 zip，和安卓的备份文件互通）；地图控制器和标记图片（Skia 画，样子同安卓）；定位、路线、距离、天气、地址定位；iOS 入口 `MainViewController(amap)` 和 `IosServices`。高德 iOS SDK 只有原生库，地图 / 搜索 / 定位通过 `AmapBridge` 接口，由第 5 步 iOS 工程里的 Swift 实现。云端识别 iOS 暂不支持（只用本机识别） |
| 5 | iOS 工程 `iosApp/`（Xcode）：Swift 实现 `AmapBridge`（高德 iOS SDK）、Info.plist（相机 / 定位 / 相册用途说明，`iosamap` 跳转白名单）、共享模块打成 framework；GitHub Actions 编出模拟器版并截图 | ✅ 完成：公开仓库 courier-ios 的「iOS 模拟器版」里，真机版（带高德，不签名）编译、链接通过；模拟器版（不带高德）在 iPhone 16 Pro 模拟器里打开引导页正常、没有闪退。地图、定位、相机要在真机上试（需要第 6 步的签名） |
| 6 | 签名、TestFlight 分发 | 需要苹果开发者账号 |

## 和安卓版不一样的地方

- **安装**：iPhone 不能直接装安装包。给别人用需要苹果开发者账号（688 元/年），用 TestFlight 发邀请链接，或者上架 App Store。
- **应用内更新**：iOS 不允许 APP 自己下载安装新版本，由 TestFlight / App Store 负责更新，123 云盘更新只用于安卓。
- **捐赠**：上架 App Store 时，给个人的打赏按苹果规定要走应用内购买，二维码收款要去掉；只用 TestFlight 内测时可以保留。目前 iOS 版先不显示捐赠入口（捐赠页只在安卓）。
- **设置页**：iOS 不显示「检查更新」和安卓的返回手势设置；云端识别、备份导入导出由各平台实现。
- **高德 Key**：高德的 Key 按平台分：安卓 Key 绑定包名和签名，iOS Key 绑定 Bundle ID，要在高德控制台再建一个「iOS 平台」的 Key。教程页、检测失败的说明、「发到电脑」已按平台自动换成对应写法。

## iOS 工程怎么编

工程文件不进仓库，由 `iosApp/project.yml`（XcodeGen）生成：

```
cd iosApp
brew install xcodegen   # 第一次
xcodegen generate
pod install             # 高德 iOS SDK（AMap3DMap、AMapSearch、AMapLocation）
open iosApp.xcworkspace
```

Xcode 编译前会自动运行 Gradle 把 `sharedUi` 打成 `SharedUi.framework`（静态库，按模拟器 / 真机和 Debug / Release 调对应的 link 任务）。Swift 部分只有入口（`iOSApp.swift`）和高德桥接（`Amap/AmapBridgeImpl.swift`、`Amap/MapImpl.swift`），界面全在共享模块。

**模拟器上没有高德地图**：高德 iOS SDK 没有苹果芯片（arm64）模拟器版，Compose Multiplatform 也不再支持 x86_64 模拟器。所以模拟器版不链接高德，换成 `Simulator/AmapBridgeStub.swift`（地图位置显示说明，搜索、定位返回「模拟器上不可用」），用来看界面；地图、定位、路线要在真机上试。按 SDK 自动选文件（`project.yml` 的 `EXCLUDED_SOURCE_FILE_NAMES`，`Podfile` 里去掉模拟器的高德链接）。
没有 Mac 时用 GitHub Actions 的「iOS 模拟器版」（`.github/workflows/ios-app.yml`，iOS 工程有改动时自动跑，也可以手动触发）编出模拟器版并截图。

## 没有 Mac 怎么开发

- 共享代码在 Linux 上就能编译出 iOS 版本，检查有没有用到 iOS 不支持的写法（例如 `Math.toDegrees`、`String.format`、`java.util.*`）：
  `./gradlew :shared:compileKotlinIosSimulatorArm64`
- 测试在 GitHub Actions 的 macOS 机器上用 iPhone 模拟器跑（`.github/workflows/ios.yml`）。私有仓库的 macOS 机器按 10 倍计时，免费额度每月约 200 分钟，一次大约 10 分钟。
- 装到真机必须有 Mac，或者开发者账号 + 云端签名。

## 共享代码的规矩

- `shared/src/commonMain` 里只能用 Kotlin 标准库和多平台库（kotlinx-datetime 等），不能用 `java.*`、`android.*`。
- 随机数用 `JavaRandom`（和 `java.util.Random` 一样的结果），日期用 `Dates`（kotlinx-datetime），当前时间用 `nowMillis()`，文件用 okio，JSON 用 kotlinx-serialization。
- 和平台有关的放 `androidMain` / `iosMain`：数据库怎么打开、设置存哪里、事务怎么开、zip 怎么打包。
- 正则不要用 `\p{IsHan}` 这类 Java 扩展写法（iOS 不支持），汉字用 `[\u4e00-\u9fa5]`。
- 测试写在 `shared/src/commonTest`，用 `kotlin.test`；只在电脑上跑的写在 `androidHostTest`，只在 iPhone 上跑的写在 `iosTest`。
