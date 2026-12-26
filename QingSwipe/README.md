# 轻滑

[安装包 1.5](./轻滑-1.5.apk) · [首页截图](./docs/home-1.5.png) · [应用内更新](../README.md#应用内更新)

**1.5** 可在「定时上滑」和「播完上滑」之间切换。悬浮条可以拖动，支持暂停、恢复和退出。播完模式跟随当前屏幕，无需先指定应用。


最低支持 Android 7.0。已有同签名的旧版时可直接安装新版。首页「检查更新」读取公开版本清单，无需登录或填写令牌。更新后若显示「去开启」，按系统提示重新开启无障碍服务。

## 第一次使用

1. 打开「轻滑」，点「去开启」或「开始上滑」。阅读[应用内引导](./docs/guide.png)，点「前往无障碍设置」。
2. 等列表滚动停止，点「轻滑 · 自动上滑」。红魔 11 Pro+ 上请看屏幕下方的黄底双箭头，其他手机上可能会看到[整行高亮](./docs/highlight.png)。如果没有自动定位，在「已下载的应用」或「已安装的服务」中查找。若已进入服务详情页，直接进行下一步。
3. 打开[详情页上方的主开关](./docs/service.png)，阅读系统权限提示，确认同意后点「允许」。无需开启「快捷方式」。
4. 回到「轻滑」，确认显示「已开启」。选好模式，点「开始上滑」。首次启动播完模式请先阅读检测说明。
5. 按住悬浮条任意位置拖动，松手即可记住位置。点「暂停」只暂停轻滑，视频自身可以继续播放。点「恢复」重新检测或重新倒计时。点红色「退出」、回到轻滑点「停止上滑」或锁屏都能结束本次任务，悬浮条随即消失。停止后可以换模式。

## 两种模式

- **定时上滑**会倒计时 3 秒，此后每 3 秒滑动一次。它会作用于当前页面，离开目标页面前请先暂停或退出。
- **播完上滑**适用于竖屏、上滑换片的视频流。启动后打开视频即可。悬浮条显示识别到的进度。连续看到进度前进、到达结尾或从末尾回到开头时，上滑一次。循环视频有时会先看到下一轮开头。切换应用或手动翻页后重新判断。
- 「等视频」表示当前没有识别出视频页面。「等播放」表示发现播放或重播按钮。「等进度」表示没有可用读数。这些状态不会按固定时间换片。
- 程序根据当前播放器的控件、进度和时间标签判断。直播、图文、隐藏进度、横屏、受保护画面和部分自绘播放器可能无法识别。手动拖进度或播放器自行换片也可能影响判断。无进度时可手动滑动。不要在不希望自动滑动的页面保持任务运行。

轻滑优先检查能否直接打开服务详情。原生 Android 对[详情页入口](https://android.googlesource.com/platform/packages/apps/Settings/+/refs/heads/main/AndroidManifest.xml#2447)设置了[权限限制](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/res/AndroidManifest.xml#5419)，普通应用通常只能打开无障碍列表。此时轻滑会请求系统定位到本服务，具体效果由系统设置决定。1.2 只对红魔 NX809J 使用该机型的定位参数，其他手机沿用通用参数。

如果手机提示「受限制的设置」，先确认安装包来源，再查看 [Android 官方说明](https://support.google.com/android/answer/12623953?hl=zh-Hans)。

## 运行范围

应用通过 [Android 无障碍手势接口](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#dispatchGesture(android.accessibilityservice.GestureDescription,%20android.accessibilityservice.AccessibilityService.GestureResultCallback,%20android.os.Handler)) 发送手势。轨迹和控制条使用[无障碍悬浮层](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_ACCESSIBILITY_OVERLAY)。实际滚动距离取决于目标应用。

定时模式无需读取窗口或截屏。仅在播完模式运行时，轻滑检查前台窗口控件，识别视频、时间和进度。发现播放控件但没有可靠的进度数值时，Android 11 及以上可在本机临时截取画面，分析进度条附近或画面下部的滑块。Android 14 及以上使用目标窗口截图。暂停、退出或锁屏后检测停止。轻滑不保存或上传画面、控件文本或观看历史。联网仅用于手动检查和下载更新。不再使用时可在系统无障碍设置中关闭该服务。

## 本机编译

用 Android Studio 打开工程根目录 `D:\Application_for_self\QingSwipe`。项目使用 Android SDK 36、Gradle 9.3.1 和 Android Gradle 插件 9.1.0。本机原来的 JAVA_HOME 指向不存在的目录，命令行构建可在当前 PowerShell 会话中使用 Android Studio 自带的 JDK。

```powershell
$env:JAVA_HOME = 'D:\androidstudio\jbr'
.\gradlew.bat assembleRelease lintRelease
```

新安装包位于 `app\build\outputs\apk\release\app-release.apk`。根目录的 APK 是本次交付的副本，重新编译不会覆盖它。

本机的签名密钥和密码保存在 `%USERPROFILE%\.android\qingswipe\`。请私下备份该目录，后续覆盖安装要使用同一签名。不要把签名文件随源码分享。没有该目录的电脑可以使用 `assembleDebug` 构建调试版。

## 验证

1.5 在红魔 11 Pro+ 的抖音竖屏视频上验证过进度跟踪、播完换片、拖动、暂停、恢复、回桌面等待和退出。Android 16 模拟器使用独立的离线测试页面，验证标准进度条、播放时间和自绘进度条换片，以及非视频进度条不触发、定时模式和锁屏停止。其他视频应用和旧系统尚未逐个验证。

在工程根目录可用以下 PowerShell 命令检查进度判断逻辑并构建独立的模拟播放器。测试模块不打入轻滑安装包。

```powershell
$src = 'app\src\main\java\cn\qingswipe\app'
$out = Join-Path $env:TEMP 'SwipeProgressTests'
javac -encoding UTF-8 -d $out "$src\PlaybackTracker.java" "$src\BarReader.java" test\ProgressChecks.java
java -cp $out cn.qingswipe.app.ProgressChecks
.\gradlew.bat -PwithTestFeed :test:assembleDebug
```

在测试模拟器上安装测试包和轻滑，启用播完模式。启动 `sample.feed/.Player` 时用字符串参数 `type` 选择 `range`、`time`、`custom` 或 `plain`。前 3 项每轮模拟 7.2 秒，最后一项只有普通进度条。屏幕上的数字统计实际收到的上滑次数。

| 1.2 测试环境 | 实测结果 |
| --- | --- |
| 红魔 11 Pro+（NX809J，RedMagicOS 11.5，Android 16） | 覆盖安装后，未授权时从「去开启」和「开始上滑」都能自动滚到「已下载的应用」中的轻滑。黄底双箭头和短提示可见，系统没有给整行变色。真机测试未操作授权开关。 |
| Android 16 模拟器 | 从 1.1 覆盖安装成功。两个入口均能定位到轻滑并[整行高亮](./docs/highlight.png)，点选后可进入[服务详情](./docs/service.png)。 |
| Android 17 模拟器 | 从「开始上滑」进入设置后看到了[整行高亮](./docs/highlight-android17.png)。测试时模拟器系统进程发生重启，仅确认了高亮画面。 |

此前在 Android 16 模拟器验证了手动授权、开始和停止上滑、跨应用连续上滑、轨迹同步、倒计时取消、重新开始、横竖屏切换、锁屏和服务关闭。尚未在允许直达详情页的厂商系统上验证该路径。
