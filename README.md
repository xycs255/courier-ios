# 派件助手 iOS 版

快递员派件助手的 iPhone / iPad 版：扫码登记面单、识别收件信息、按地址规划派送路线、送达签收。

界面和业务逻辑用 **Kotlin Multiplatform + Compose Multiplatform** 写，和安卓版共用同一套代码（`shared/`、`sharedUi/`）；
iOS 专用的部分（相机、Apple Vision 文字识别、相册、文件、高德地图 iOS SDK）在 `sharedUi/src/iosMain` 和 `iosApp/`。

- 编译方法、进度和注意事项见 [docs/ios.md](docs/ios.md)
- 装到自己的 iPhone（免费 Apple ID 签名，7 天有效）：Releases 里下载「iOS 测试包」，步骤见 [docs/ios-install.md](docs/ios-install.md)
- 没有 Mac 也能编：GitHub Actions「iOS 模拟器版」会编出模拟器版并截图

安卓版目前不公开。
