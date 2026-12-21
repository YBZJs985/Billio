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

收款码由作者提供，二次分发时请检查收款对象。第三方品牌标识归各自权利人所有。
