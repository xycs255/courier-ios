# iOS 测试包：用自己的 Apple ID 签名安装（免费，7 天有效）

没有苹果开发者账号也能装：用自己的 Apple ID 免费签名，装上后 **7 天有效**，到期后 APP 打不开，重新签名安装一次就好（数据还在）。

## 准备

- 一台 Windows 或 Mac 电脑、iPhone 数据线
- 一个 Apple ID（建议另外注册一个专门用来签名的）
- 安装包：GitHub 上 courier-ios 仓库 → Releases →「iOS 测试包」→ 下载 `CourierHelper-iOS-…-unsigned.ipa`
- 签名工具 **Sideloadly**（sideloadly.io，Windows / Mac 都有）
  - Windows 还要装苹果官网版的 iTunes 和 iCloud（不要用微软商店版）

## 安装

1. iPhone 用数据线连电脑，手机上点「信任此电脑」。
2. 打开 Sideloadly，把 .ipa 拖进去，填 Apple ID，点 Start，按提示输入密码（开了双重认证要输验证码）。
3. iPhone 上：**设置 → 隐私与安全性 → 开发者模式**，打开并重启（iOS 16 起需要，只开一次）。
4. iPhone 上：**设置 → 通用 → VPN 与设备管理**，点你的 Apple ID → 信任。
5. 打开「派件助手」。

## 7 天到期后

用同一个 Apple ID、同一个安装包（或新版）再按「安装」的第 2 步签一次，覆盖安装，数据不会丢。
Sideloadly 可以设成连着电脑时自动重新签名；也可以用 AltStore（altstore.io），在同一 Wi-Fi 下自动续签。

## 高德地图 Key

iOS 的高德 Key 要单独申请：高德控制台 → 添加 Key → 服务平台选「iOS 平台」，填 **Bundle ID**。
Bundle ID 以 APP 里「我的 → 地图与定位」显示的为准（Sideloadly 签名时如果改了 Bundle ID，就填改过的那个）。

## 地图空白或黑屏

- 地图没加载出来时，APP 会先自动换一张新地图重试一次；还不行，地图位置会出现「地图空白？点这里重新加载」，点一下重建地图。
- 确定出问题时（Key 和 Bundle ID 对不上、没填 Key、地图视图没显示出来）会直接盖一层说明，写明原因、当前 Bundle ID 和修改办法。
- 用 5G 才黑：到系统「设置 → 蜂窝网络」，给派件助手打开开关（国行 iPhone 第一次联网选了「仅无线局域网」会这样）。

## 限制

- 免费 Apple ID 最多同时装 3 个自签 APP，每 7 天最多新建 10 个 App ID。
- 只能装在用数据线连过、签过名的那台 iPhone 上；给别人用要在他的手机上各签一次。
- 正式分发（TestFlight、App Store）需要苹果开发者账号，见 docs/ios.md 第 6 步。
