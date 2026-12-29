# 我的 Android 应用

[一次下载全部最新版 APK](https://github.com/123szb/AndroidApps/releases/latest/download/AndroidApps.zip) · [版本记录与校验值](https://github.com/123szb/AndroidApps/releases)

直接下载并解压，无需登录。只需打开要更新的 APK，按 Android 提示确认安装。无需卸载旧版。

| 应用 | 工程与使用说明 | 当前安装包 | 作用 |
| --- | --- | --- | --- |
| 轻滑 | [QingSwipe](./QingSwipe/README.md) | [轻滑 1.5](./QingSwipe/轻滑-1.5.apk) | 定时上滑或识别竖屏视频播完再上滑，可拖动、暂停、恢复和退出 |
| 青络 | [IPv6Pilot](./IPv6Pilot/README.md) | [青络 1.3](./IPv6Pilot/青络-1.3.apk) | 优先使用 IPv6，按应用统计流量 |
| 轻跃 | [QingSkip](./QingSkip/README.md) | [轻跃 1.7](./QingSkip/轻跃-1.7.apk) | 全屏查找广告跳过提示，支持暂停广告、本地 OCR、图形识别和位置学习 |
| 拾音 | [ShiYin](./ShiYin/README.md) | [拾音 0.2.2](./ShiYin/拾音-0.2.2.apk) | 音乐采集、分曲、曲库搜索、我喜欢和后台播放 |
| 双途 | [ShuangTu](./ShuangTu/README.md) | [双途 1.2](./ShuangTu/双途-1.2.apk) | 在 Wi-Fi 和蜂窝网络之间按连接选路 |
| 流影 | [LiuYing](./LiuYing/README.md) | [流影 0.1.1](./LiuYing/流影-0.1.1.apk) | 游戏和视频补帧实验版、悬浮帧率监测 |
| 遥境 | [YaoJing](./YaoJing/README.md) | [遥境 0.7.1](./YaoJing/遥境-0.7.1.apk) | 扫码直连 IPv6，手机与平板均可离线语音输入到电脑，配套 [Windows 0.6.1](./YaoJing/Windows/YaoJing-0.6.1.exe) |
| 静域 | [JingYu](./JingYu/README.md) | [静域 0.3](./JingYu/静域-0.3.apk) | 真实环境分段对比、录音滤波、多频反相预测与低频试听 |
| 岛匠 | [DaoJiang](./DaoJiang/README.md) | [岛匠 1.5.0](./DaoJiang/岛匠-1.5.0.apk) | 海岛奇兵腾讯国服。按勾选顺序查找，支持暂停、立即检查、灭屏回访及新建首座。自动操作有封号风险 |
| 岛匠国际版 | [DaoJiangGlobal](./DaoJiangGlobal/README.md) | [岛匠国际版 1.4.0](./DaoJiangGlobal/岛匠国际版-1.4.0.apk) | 海岛奇兵国际服简体中文界面。独立安装，支持暂停、立即检查、灭屏回访和施工研究分别计时。自动操作有封号风险 |

## 应用内更新

1. 旧版仍可能要求授权。首次从上表或合集下载对应新版并覆盖安装，保留原数据。
2. 此后在首页点「检查更新」，直接读取[公开版本清单](https://github.com/123szb/AndroidApps/releases/latest/download/updates.json)，无需账号和令牌。拾音进入前台时也会检查，仅发现新版才提醒。
3. 有新版时点「下载并安装」。应用只下载自己的 APK，校验大小、SHA-256、包名、版本和签名。按 Android 提示允许安装并确认。安装前先保存正在进行的任务。
4. 新版打开首页时删除旧版保存在应用内的授权信息。曾专门为旧版创建 GitHub 令牌的用户可在 GitHub 设置中撤销它。

## 开发与发布

克隆整个仓库，保留同级 shared/updater 共享源码目录，再在 Android Studio 中单独打开任一工程目录。各应用保留历史安装包。青络和双途都使用 Android 本地 VPN，同一用户一次只能启用其中一个。签名文件由开发者本机保管。

将验证过的签名安装包与对应源码一起推送到 main。GitHub Actions 会按各工程的 versionName 提取当前安装包，发布每个应用独立的「包名-版本号-版本名.apk」、最新版合集、updates.json 与 SHA-256 清单。应用内更新使用发布清单中的 SHA-256。可在 Actions 中手动重新运行 Bundle APKs。打包过程不需要签名密钥。
