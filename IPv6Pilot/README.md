# 青络 1.2

[下载安装包](./青络-1.2.apk) · [首页](./docs/running-1.1.png) · [应用管理](./docs/apps-1.1.png) · [流量明细](./docs/usage.png) · [模拟器测试记录](./docs/tests-1.1.md)

**1.2** 新增「检查更新」。第一次请覆盖安装本版，之后可在应用中检查并下载新版。首次使用需配置私有仓库只读授权，详见[更新说明](../README.md#应用内更新)。

青络管理你选中的应用在 Wi-Fi 上的连接。它在手机本地转发数据，不需要 Root、远程代理或无障碍服务。支持 Android 10 及以上的 64 位 ARM 手机和 x86-64 模拟器。

从 [1.0](./青络-1.0.apk) 升级时，先停止青络，直接覆盖安装即可。保留原有选择、设置和最近 7 天的总量。旧版没有保存分应用记录，这部分归在「旧版用量」。

## 第一次使用

1. 连接校园 Wi-Fi，完成学校的登录认证。先停止 PCAPdroid 等 VPN，以免现有连接被替换。
2. 点[应用管理](./docs/apps-1.1.png)，勾选要管理的应用，或点右上角[全选](./docs/select-all.png)，再点「保存选择」。有搜索词时，[全选和清空只影响搜索结果](./docs/filter.png)。返回会放弃本次未保存的修改。
3. 保持「IPv6 优先」，点「开启青络」。阅读本地 VPN 说明，同意后按系统提示授权。通知权限用于在通知栏显示用量和「停止」按钮。
4. 使用刚才选中的应用，返回青络。首页显示今日 IPv6 占比、IPv6 和 IPv4 用量及合计。运行期间也能点顶部卡片查看[流量明细](./docs/usage.png)。
5. 随时点首页「停止运行」或通知里的「停止」。要换应用、改额度或改策略，先停止再调整。

## 怎么看流量

- 想找出消耗 IPv4 最多的应用，点「流量明细」中的「按总量排序」，选择「按 IPv4 从高到低」。可在今天、昨天、[近 7 天](./docs/weekly.png)之间切换，也可按 IPv6 或合计排序。
- 每一行显示该应用的合计、IPv6 和 IPv4 用量。点[应用名称](./docs/per-app.png)可看所选时段的精确字节数和逐日用量。点[每日汇总](./docs/daily.png)可看全部应用的每日总量，再点具体日期可查看当天的分应用记录。页面数字会四舍五入，合计按原始字节计算。
- 勾选后即使还没有用量，也会显示 0 B。取消勾选后，原有记录标成[已移出](./docs/removed.png)，保留在对应日期的总量中。清空选择不会删除历史用量。
- 多个已选应用若共用同一个 Android 身份，应用管理中提示「含共享」，明细将共享部分合并为一行，只计一次。系统无法确定来源的连接单列为「未识别来源」。这两种情况都不会把流量平均分配给不同应用。

## 两种模式

- **IPv6 优先**适合日常使用。对能配对的双栈域名，先尝试 IPv6 的 TCP 连接，失败时立即尝试 IPv4，等待 300 毫秒仍未连通时也会尝试 IPv4。应用数据只发给先连通的一方。
- **仅 IPv6**会禁止受管应用通过青络建立 IPv4 数据连接。视频、登录或其他内容可能加载不出来。切回优先模式可恢复 IPv4 回退。
- 在优先模式下，点已选应用右侧的规则，可以对单个应用启用「仅 IPv6」。全局「仅 IPv6」生效时所有受管应用都受限制。若多个应用共用 Android 身份，按更严格的规则处理。混用策略时，系统如果不能确定连接所属应用，青络会拒绝该连接的 IPv4 回退。

## 上限与计费

[每日 IPv4 上限](./docs/limit.png)可输入整数 MB，0 表示不限制。1 MB 按 1,048,576 字节计算，额度由所有受管应用共享。达到上限后[停止转发 IPv4](./docs/limitReached.png)，仍可使用 IPv6。切换应用、重启青络或重新连接 Wi-Fi 不重置当日额度。每天按手机本地时间零点重置。

青络按转发到连接两端的 TCP、UDP 有效数据计数，包含上传和下载。握手、协议头、重传、系统 DNS 请求、未选应用、停用期间以及断网前已在传输的数据都可能使学校账单与本地数字不同。运行中约每秒保存一次，异常退出时最后一段数据可能尚未保存。**本地上限不能保证校园网不再扣量。** 在大连理工大学可通过「i大工」的网络自助服务核对实际用量。模拟器测试没有验证学校计费。

## 网络与隐私

- [网络设置](./docs/settings.png)默认使用智能解析。青络向当前 Wi-Fi 的 Android 系统解析器查询地址，不强制切换到指定公网 DNS。若某个应用遇到解析问题，可关闭「智能解析」，让应用直接使用原始解析结果，此时优先模式不再主动改选地址。
- 有些应用自带加密 DNS、使用固定 IP 或缓存旧地址。青络无法为所有连接确定同一服务的另一种地址。原本直接连接 IPv6 的请求仍走 IPv6。只有 IPv4 的服务器也不会因此得到原生 IPv6。
- 对可配对的 UDP 连接优先选 IPv6，只在建连立即失败时尝试 IPv4。青络不会重复发送 UDP 数据，因而不能保证 QUIC 或游戏连接在无回应时自动切换。暂不转发 ICMP 等其他协议。
- 默认离开 Wi-Fi 时停止。勾选「等待 Wi-Fi 自动恢复」后，在本次运行期间会等待下一次 Wi-Fi 连接，适用于任意 Wi-Fi。等待期间恢复系统联网，可能消耗手机卡流量。手动停止后不会自行启动。
- 数据在本机处理，不解密 HTTPS，不保存访问历史或抓包文件。内存中短暂保存配对地址。本机保存选中的应用包名、偏好和最近 7 天按应用和协议划分的每日用量及合计，启动转发和运行中跨天时清理过期用量。数据不会自动上传。系统只允许同一用户同时使用一个普通 VPN。
- 若应用列表为空，请在手机的权限管理中查看是否允许青络读取可启动应用列表。没有选择应用时不会开启全机接管。

## 工程结构

| 位置 | 功能 |
| --- | --- |
| [MainActivity.java](./app/src/main/java/cn/qingluo/pilot/MainActivity.java) | 首页、授权、每日额度和统计 |
| [AppsActivity.java](./app/src/main/java/cn/qingluo/pilot/AppsActivity.java) | 搜索、批量选择、今日用量和例外规则 |
| [UsageActivity.java](./app/src/main/java/cn/qingluo/pilot/UsageActivity.java) | 分应用明细、排序、每日汇总和最近 7 天 |
| [Traffic.java](./app/src/main/java/cn/qingluo/pilot/Traffic.java) | 保存及汇总 IPv4 和 IPv6 数据，单列旧版用量 |
| [PilotService.java](./app/src/main/java/cn/qingluo/pilot/PilotService.java) | 本地 VPN、Wi-Fi 状态和通知 |
| [engine](./engine) | Go 转发引擎、Android JNI 接口和单元测试 |
| [probe](./probe) 与 [test](./test) | 可选的模拟器测试应用与电脑本地回显服务，均不打入青络 APK |

Android 的 [VpnService](https://developer.android.com/develop/connectivity/vpn) 只接管所选应用。转发引擎使用 [gVisor netstack](https://gvisor.dev/docs/architecture_guide/networking/) 处理虚拟网卡交付的包。连接绑定到物理 Wi-Fi。对于满足条件的 A 和 AAAA 应答，使用保留地址段 `198.19.0.0/16` 的临时地址关联一对目标 IP，避免凭共享 IP 猜测域名。该保留段不可用作真实目的地。TCP 连接尝试借鉴了 [Happy Eyeballs](https://www.rfc-editor.org/rfc/rfc8305.html)，这里仅实现同一对地址的竞争。依赖版本锁定在 [go.mod](./engine/go.mod) 和 [go.sum](./engine/go.sum)，授权文本见 [NOTICE.txt](./app/src/main/assets/NOTICE.txt)。

## Windows 本机编译

用 Android Studio 打开 `D:\Application_for_self\IPv6Pilot`。当前工程使用 SDK 36、NDK 29.0.14206865、Gradle 9.3.1、Android Gradle 插件 9.1.0 和 Go 1.26.12。界面使用 Java 和原生 Android 控件。构建会为 arm64-v8a、x86_64 自动编译 Go 动态库。本机安装的 Go 仅供本工程调用，不需要修改系统 PATH。

```powershell
Set-Location 'D:\Application_for_self\IPv6Pilot'
$env:JAVA_HOME = 'D:\androidstudio\jbr'
.\gradlew.bat :app:assembleRelease :app:lintRelease
```

输出为 `app\build\outputs\apk\release\app-release.apk`。项目目录的青络 1.1 是验证过的交付副本。构建不会自动替换它。

在其他 Windows 电脑上，安装对应 SDK 和 NDK，将 Go 添加到 PATH 或传入 `-PgoBinary=完整路径`。本机默认使用 `%LOCALAPPDATA%\Android\GoPilot\go\bin\go.exe`。本机发布签名文件保存在 `%USERPROFILE%\.android\ipv6pilot\`，与轻滑分开。请私下备份签名目录，勿随源码分发。无签名时可使用 `:app:assembleDebug`。
