# Billio 折叠记账

面向 Android 手机与折叠屏的本地优先记账应用，支持账本、资产、预算、订阅、专款荷包、统计与备份。

[下载正式版](https://github.com/YBZJs985/Billio/releases/latest)

<p align="center">
  <a href="docs/screenshots/home-fold-outer.png"><img src="docs/screenshots/home-fold-outer.png" width="23%" alt="Billio 账单首页 · 外屏竖屏"></a>
  <a href="docs/screenshots/home-fold-landscape.png"><img src="docs/screenshots/home-fold-landscape.png" width="45%" alt="Billio 账单首页 · 内屏横屏"></a>
  <a href="docs/screenshots/home-fold-portrait.png"><img src="docs/screenshots/home-fold-portrait.png" width="23%" alt="Billio 账单首页 · 内屏竖屏"></a>
</p>

## 本地构建

需要 JDK 21、Android SDK 35 和 Python 3。Windows 使用 gradlew.bat，macOS 和 Linux 使用 ./gradlew。

~~~sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
~~~

默认包含面向 arm64 的 LiteRT 运行库。其他架构可添加 `-PbillioLiteRt=false` 构建轻量版。调试包与官方签名不同，请在独立设备或模拟器上验证，保留手机上的正式版与账本。

## 应用更新

在 local.properties 或 Gradle 属性中配置 `GITHUB_UPDATE_REPO=YBZJs985/Billio`。启动和手动检查使用 GitHub 最新正式 Release。建议资产名包含 Android versionCode，例如 `Billio-v0.1.97-b99.apk`。安装前会检查包名、递增版本码和签名。

可选内测服务通过 `BETA_UPDATE_PROXY_URL` 指向 HTTPS /check 端点。未配置时公开通道独立工作。内测口令仅在验证成功后使用 Android Keystore 加密保存，关闭内测即清除。

worker/index.mjs 为只读查询服务。在 Cloudflare 设置 BETA_PASSWORD、PGYER_APP_KEY、PGYER_API_KEY 三个 Secret。可选的 Pages 入口位于 worker/gateway，通过 UPDATES 服务绑定调用 Worker。请勿提交本地配置、口令、签名材料或个人账单。

## 项目结构

- app 包含 Android 源码、资源、测试和 Room schema。
- design-lint 与 tools/design 提供界面规范检查。
- app/libs 保留 zip4j 库与许可文本。

## 使用许可

© 2026 懿苯正惊 · [Billio 非商业使用及衍生作品授权协议 1.0（中英文）](LICENSE)

Billio 公开源码，个人非商业记账永久免费。欢迎学习、研究和修改，私下自用的修改无需公开。

- 分发时须保留原作者署名、版权声明、原仓库地址和许可全文，并沿用相同条款。公开分发时须同时免费公开对应版本的完整源码和构建说明。
- 修改版须明确标注为非官方版本，说明修改者和主要变更。请尊重用户隐私和第三方权利。
- 未经原作者事先书面授权，禁止商业使用、收费分发、广告变现、换皮牟利或借本项目募集资金。

第三方组件和素材适用各自的许可。完整条款以[协议中文正文](LICENSE)为准。
