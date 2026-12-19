# 我的 Android 应用

[一次下载全部最新版 APK](https://github.com/123szb/AndroidApps/releases/latest/download/AndroidApps.zip) · [版本记录与校验值](https://github.com/123szb/AndroidApps/releases)

登录有权限的 GitHub 账号后下载并解压。只需打开要更新的 APK，按 Android 提示确认安装。无需卸载旧版。

| 应用 | 工程与使用说明 | 当前安装包 | 作用 |
| --- | --- | --- | --- |
| 轻滑 | [QingSwipe](./QingSwipe/README.md) | [轻滑 1.2](./QingSwipe/轻滑-1.2.apk) | 定时上滑，显示轨迹，支持随时停止 |
| 青络 | [IPv6Pilot](./IPv6Pilot/README.md) | [青络 1.1](./IPv6Pilot/青络-1.1.apk) | 优先使用 IPv6，按应用统计流量 |
| 轻跃 | [QingSkip](./QingSkip/README.md) | [轻跃 1.2](./QingSkip/轻跃-1.2.apk) | 自动跳过开屏广告，可选关闭广告弹窗 |
| 拾音 | [ShiYin](./ShiYin/README.md) | [拾音 0.1.2](./ShiYin/拾音-0.1.2.apk) | 音乐采集、分曲和后台播放，当前为测试版 |
| 双途 | [ShuangTu](./ShuangTu/README.md) | [双途 1.0](./ShuangTu/双途-1.0.apk) | 在 Wi-Fi 和蜂窝网络之间按连接选路 |

## 开发与发布

在 Android Studio 中单独打开表中任一工程目录。各应用保留历史安装包。青络和双途都使用 Android 本地 VPN，同一用户一次只能启用其中一个。签名文件由开发者本机保管。

将验证过的签名安装包与对应源码一起推送到 main。GitHub Actions 会按各工程的 versionName 提取当前安装包，生成只含最新版 APK 的压缩包和 SHA-256 清单。可在 Actions 中手动重新运行 Bundle APKs。打包过程不需要签名密钥。
