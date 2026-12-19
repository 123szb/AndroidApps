# 我的 Android 应用

[一次下载全部最新版 APK](https://github.com/123szb/AndroidApps/releases/latest/download/AndroidApps.zip) · [版本记录与校验值](https://github.com/123szb/AndroidApps/releases)

登录有权限的 GitHub 账号后下载并解压。只需打开要更新的 APK，按 Android 提示确认安装。无需卸载旧版。

| 应用 | 工程与使用说明 | 当前安装包 | 作用 |
| --- | --- | --- | --- |
| 轻滑 | [QingSwipe](./QingSwipe/README.md) | [轻滑 1.3](./QingSwipe/轻滑-1.3.apk) | 定时上滑，显示轨迹，支持随时停止 |
| 青络 | [IPv6Pilot](./IPv6Pilot/README.md) | [青络 1.2](./IPv6Pilot/青络-1.2.apk) | 优先使用 IPv6，按应用统计流量 |
| 轻跃 | [QingSkip](./QingSkip/README.md) | [轻跃 1.3](./QingSkip/轻跃-1.3.apk) | 自动跳过开屏广告，可选关闭广告弹窗 |
| 拾音 | [ShiYin](./ShiYin/README.md) | [拾音 0.2.1](./ShiYin/拾音-0.2.1.apk) | 音乐采集、分曲、曲库搜索、我喜欢和后台播放 |
| 双途 | [ShuangTu](./ShuangTu/README.md) | [双途 1.1](./ShuangTu/双途-1.1.apk) | 在 Wi-Fi 和蜂窝网络之间按连接选路 |
| 流影 | [LiuYing](./LiuYing/README.md) | [流影 0.1.0](./LiuYing/流影-0.1.0.apk) | 游戏和视频补帧实验版、悬浮帧率监测 |

## 应用内更新

旧版没有更新入口，先从上方下载合集或单独的 APK，按需覆盖安装一次。此后在各应用首页点「检查更新」。拾音 0.2.1 起，保存只读授权后还会在进入前台时检查，只在发现新版时提醒。各应用均不在后台定时联网。

1. 本仓库是私有的。首次使用时，在 GitHub 登录有访问权的账号，打开[创建细粒度令牌](https://github.com/settings/personal-access-tokens/new?name=AndroidApps&contents=read)，选择资源所有者 123szb，设置有效期。在 Only select repositories 中仅选择 AndroidApps，将 Contents 设为 Read-only，其他权限保留最小默认值。该权限也可读取本仓库源码。不要使用写权限令牌或把令牌发到聊天里。
2. 回到应用粘贴令牌，点「检查更新」。各应用的授权互相隔离。可选用 Android Keystore 加密保存；取消勾选仅本次使用。使用「清除授权」移除本应用的本地记录。令牌失效时在 GitHub 重新生成，泄露时在 GitHub 撤销。
3. 有新版时点「下载并安装」。系统如有提示，确认允许此应用安装未知应用后返回。应用只下载自己的完整 APK，核对 SHA-256、包名、版本和签名，随后由 Android 询问是否更新。先停止采集、播放、自动滑动或 VPN 等运行中的任务。安装失败时保留原应用，不要卸载清数据。

## 开发与发布

克隆整个仓库，保留同级 shared/updater 共享源码目录，再在 Android Studio 中单独打开任一工程目录。各应用保留历史安装包。青络和双途都使用 Android 本地 VPN，同一用户一次只能启用其中一个。签名文件由开发者本机保管。

将验证过的签名安装包与对应源码一起推送到 main。GitHub Actions 会按各工程的 versionName 提取当前安装包，发布每个应用独立的「包名-版本号-版本名.apk」、最新版合集与 SHA-256 清单。应用内更新使用 GitHub Release 资产提供的 SHA-256。可在 Actions 中手动重新运行 Bundle APKs。打包过程不需要签名密钥。
