# 轻滑

[安装包 1.3](./轻滑-1.3.apk) · [首页截图](./docs/home.png) · [上滑轨迹实测](./docs/swipe.png)

**1.3** 新增「检查更新」。第一次请覆盖安装本版，之后可在应用中检查并下载新版。首次使用需配置私有仓库只读授权，详见[更新说明](../README.md#应用内更新)。

最低支持 Android 7.0。把根目录的 `轻滑-1.3.apk` 传到手机安装即可。使用本项目同一签名的 1.0、1.1 可直接覆盖安装。

## 第一次使用

1. 打开「轻滑」，点「去开启」或「开始上滑」。阅读[应用内引导](./docs/guide.png)，点「前往无障碍设置」。
2. 等列表滚动停止，点「轻滑 · 自动上滑」。红魔 11 Pro+ 上请看屏幕下方的黄底双箭头，其他手机上可能会看到[整行高亮](./docs/highlight.png)。如果没有自动定位，在「已下载的应用」或「已安装的服务」中查找。若已进入服务详情页，直接进行下一步。
3. 打开[详情页上方的主开关](./docs/service.png)，阅读系统权限提示，确认同意后点「允许」。无需开启「快捷方式」。
4. 回到「轻滑」，确认显示「已开启」，再点「开始上滑」。应用会退到后台，请在 3 秒倒计时内切换到想看的页面。
5. 屏幕中间会出现绿色轨迹，每 3 秒向上滑动一次。点红色悬浮按钮「停止」、回到应用点「停止上滑」或锁屏都能结束。解锁后要手动重新开始。

轻滑优先检查能否直接打开服务详情。原生 Android 对[详情页入口](https://android.googlesource.com/platform/packages/apps/Settings/+/refs/heads/main/AndroidManifest.xml#2447)设置了[权限限制](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/res/AndroidManifest.xml#5419)，普通应用通常只能打开无障碍列表。此时轻滑会请求系统定位到本服务，具体效果由系统设置决定。1.2 只对红魔 NX809J 使用该机型的定位参数，其他手机沿用通用参数。

如果手机提示「受限制的设置」，先确认安装包来源，再查看 [Android 官方说明](https://support.google.com/android/answer/12623953?hl=zh-Hans)。

## 运行范围

手势作用于当前屏幕，切换应用后仍会继续。切到其他页面前，如不希望继续上滑，请先停止。应用不会判断是否滑到了底部，每页实际滚动的距离取决于目标应用。

应用通过 [Android 无障碍手势接口](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#dispatchGesture(android.accessibilityservice.GestureDescription,%20android.accessibilityservice.AccessibilityService.GestureResultCallback,%20android.os.Handler)) 发送手势。轨迹和停止按钮使用[无障碍悬浮层](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_ACCESSIBILITY_OVERLAY)。联网仅用于手动检查和下载更新，不读取窗口内容或截屏。不再使用时可在系统无障碍设置中关闭该服务。

## 本机编译

用 Android Studio 打开工程根目录 `D:\Application_for_self\QingSwipe`。项目使用 Android SDK 36、Gradle 9.3.1 和 Android Gradle 插件 9.1.0。本机原来的 JAVA_HOME 指向不存在的目录，命令行构建可在当前 PowerShell 会话中使用 Android Studio 自带的 JDK。

```powershell
$env:JAVA_HOME = 'D:\androidstudio\jbr'
.\gradlew.bat assembleRelease lintRelease
```

新安装包位于 `app\build\outputs\apk\release\app-release.apk`。根目录的 APK 是本次交付的副本，重新编译不会覆盖它。

本机的签名密钥和密码保存在 `%USERPROFILE%\.android\qingswipe\`。请私下备份该目录，后续覆盖安装要使用同一签名。不要把签名文件随源码分享。没有该目录的电脑可以使用 `assembleDebug` 构建调试版。

## 验证

| 1.2 测试环境 | 实测结果 |
| --- | --- |
| 红魔 11 Pro+（NX809J，RedMagicOS 11.5，Android 16） | 覆盖安装后，未授权时从「去开启」和「开始上滑」都能自动滚到「已下载的应用」中的轻滑。黄底双箭头和短提示可见，系统没有给整行变色。真机测试未操作授权开关。 |
| Android 16 模拟器 | 从 1.1 覆盖安装成功。两个入口均能定位到轻滑并[整行高亮](./docs/highlight.png)，点选后可进入[服务详情](./docs/service.png)。 |
| Android 17 模拟器 | 从「开始上滑」进入设置后看到了[整行高亮](./docs/highlight-android17.png)。测试时模拟器系统进程发生重启，仅确认了高亮画面。 |

此前在 Android 16 模拟器验证了手动授权、开始和停止上滑、跨应用连续上滑、轨迹同步、倒计时取消、重新开始、横竖屏切换、锁屏和服务关闭。尚未在允许直达详情页的厂商系统上验证该路径。
