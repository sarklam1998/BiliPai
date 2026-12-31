# BiliPai TV

本 fork 的 Android 构建与发布目标是 `:app-tv`，包名为 `com.android.bilipai.tv`。最低 Android 8.0（API 26），分发包仅含 arm64-v8a。

## 遥控器

| 场景 | 操作 |
| --- | --- |
| 浏览 | 方向键移动，确认打开。首列向左进入侧栏，向右或返回回到内容。菜单键切换侧栏，搜索键打开搜索。 |
| 视频网格 | 长按确认调节列数，左右切换密度，确认或返回退出。 |
| 搜索 | 确认唤起系统输入法，选择联想词或提交关键词。 |
| 播放 | 确认暂停或继续，上下打开控制栏，左右以 10 秒为单位预览，确认跳转，返回取消。控制栏打开时可先选择进度条。 |
| 弹幕 | 播放时按菜单键或在控制栏选择弹幕设置。 |
| 相关推荐连播 | 在设置单独开启，倒计时期间按返回取消。 |

## 构建与发布

使用 JDK 21、Android SDK Platform 37.2 及 Build Tools 36.0.0 和 37.0.0。在仓库根目录运行以下命令。

```bash
bash scripts/ci_verify.sh Debug
bash scripts/ci_verify.sh Release
```

两种构建都会检查 TV 模块边界并运行 TV 单测。Release 输出为 `app-tv/build/outputs/apk/release/app-tv-release-unsigned.apk`。单独构建可执行 `./gradlew --configure-on-demand -PtvArm64Only=true :app-tv:assembleRelease`。

分支与 PR 仅生成调试 APK。发布标签使用 `v*` 或 `tv-v*`，工作流签名后仅上传 TV APK，版本信息嵌入发布说明供更新检查读取。发布前递增 TV 的 versionCode 和 versionName，更新 CHANGELOG.md 第一节。

签名沿用 ABTV 的 PKCS#12 证书。GitHub Actions 需要配置 `RELEASE_KEYSTORE_BASE64`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`。在本地使用同一证书签名后，设置好 ANDROID_HOME 并运行 `bash scripts/release_smoke_gate.sh 已签名的APK路径` 校验签名、对齐、包名、TV 入口、安装权限、最低 SDK 和 ABI。本地和 CI 都会比对 beta.2 使用的 ABTV 证书公开指纹，签名不一致时阻止发版。

## 应用内升级

从 0.2.0-beta.3 开始，TV 冷启动时检查一次更新。有新版时在首页或设置页提示。进入「设置 → 版本与反馈」可切换更新源，再选择「检查 TV 更新」。默认 GitHub 直连，镜像可选 gh-proxy.org 和 gh-proxy.com。检查和下载使用同一来源，切换后重新检查，不会自动改走其他源。使用镜像时，镜像服务会接收更新请求。

确认下载后可查看进度、取消或收起弹窗。收起后可在设置中重新打开，退出应用进程可能中断下载。校验通过后选择「安装更新」，首次安装按系统提示允许本应用安装未知应用，返回后在系统安装器内确认。电视厂商或管理员可能限制安装。安装失败时可回到设置重试。

工作流将签名后 APK 的 SHA-256 和版本信息写入 GitHub Release 说明末尾的 `<!-- tv-build … -->` 注释。请保留该注释和 `BiliPai-TV-arm64-v8a.apk` 附件名。客户端读取本仓库最近 20 条公开发布，比较 Android 版本码和版本名（含 beta 序号），只接受与已安装应用签名相同、包名为 `com.android.bilipai.tv` 的更高版本。旧版 0.2.0-beta.2 仍需手动安装本次 APK 才能使用应用内下载。
