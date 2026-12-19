# 青络 1.1 模拟器测试

测试使用 Android 16（API 36）x86-64 模拟器、两个不同包名的测试应用，以及电脑上的本地 IPv4 和 IPv6 回显服务。没有操作真机。下表是同一天、恢复两款应用勾选后，在[流量明细](./usage.png)和[每日汇总](./daily.png)核对的结果，单位为字节。

| 来源 | IPv6 | IPv4 | 合计 |
| --- | ---: | ---: | ---: |
| [6 Pilot Two](./per-app.png) · 仅 IPv6 | 2,400,060 | 0 | 2,400,060 |
| 6 Pilot Test · IPv6 优先 | 52 | 1,200,043 | 1,200,095 |
| [旧版用量](./upgrade.png) | 26 | 482 | 508 |
| **总量** | **2,400,138** | **1,200,525** | **3,600,663** |

两款测试应用的用量加上旧版用量，与总量逐字节一致。[首页](./running-1.1.png)显示 IPv6 占比 66.7%，IPv6 2.3 MB，IPv4 1.1 MB，合计 3.4 MB。每次普通 TCP 或 UDP 测试发出 4 字节，收到 9 字节。大文件测试把其中一次 TCP 回复换成 1,200,000 字节，合计包含请求和回复。受阻的 IPv4 连接没有增加 IPv4 用量。

## 已验证的情形

| 操作 | 实际结果 |
| --- | --- |
| 全选、保存、重新启动转发 | 模拟器中列出的 [21 个应用](./select-all.png)全部选中，启动和停止正常。[未发生流量的应用](./all-usage.png)显示为 0 B |
| 搜索 Pilot 后批量操作 | 全选后清空搜索结果，已选应用从 21 变成 19。清空全部后再[全选搜索结果](./filter.png)，只选中两个测试应用。已有的单应用规则保留 |
| 更新与重启 | 从 1.0 保留了 508 B。覆盖安装、停止、退出进程再启动后，原有用量仍在，没有重复计数 |
| 取消勾选 | [已移出](./removed.png)的应用仍能联网，测试应用上报未经过 VPN。发出新请求前后总量均为 2,400,646 B。保留勾选的另一应用再传输 1,200,017 B，合计达到 3,600,663 B |
| 查看与排序 | 今天、昨天、[近 7 天](./weekly.png)和点选具体日期可切换。按 IPv6 排序时 6 Pilot Two 在前，按 IPv4 排序时 6 Pilot Test 在前。点击单行可查精确字节数和逐日用量 |
| 并发统计 | 32 个并发任务写入两个应用的计数，未识别来源为零，两个应用各自的 IPv4、IPv6 均正确。再次读取增量为零 |
| 构建验证 | Windows 和 Android 模拟器上的 Go 测试通过，go vet 和 Android Lint 通过。APK 签名与 1.0 相同，16 KB 对齐检查通过 |

模拟器安装的文件与[青络 1.1 安装包](../青络-1.1.apk)的 SHA-256 相同。

```text
694C1DC8818483BB141C0AB65781096AAB96848393B44331D35CA541AA4BBE41
```

本轮使用本地回显服务验证计数，没有测量校园网实际扣量或公网 IPv6 质量。未在真机验证厂商后台限制、共用系统身份的应用和跨午夜长连接。

## 复测两个应用

按[本地回显服务说明](./tests.md#重复测试)启动本机服务，使用新的测试模拟器。在工程目录中执行以下 PowerShell 命令，将序列号换成该模拟器的实际序列号。两个测试包使用相同的构建输出路径，所以每次构建后立即安装对应的包。

```powershell
$env:JAVA_HOME = 'D:\androidstudio\jbr'
$emu = 'emulator-5586'
adb -s $emu install -r .\青络-1.1.apk
.\gradlew.bat -PwithProbe :probe:assembleDebug
adb -s $emu install -r .\probe\build\outputs\apk\debug\probe-debug.apk
.\gradlew.bat -PwithProbe -PsecondProbe :probe:assembleDebug
adb -s $emu install -r .\probe\build\outputs\apk\debug\probe-debug.apk
```

勾选两个测试应用，给 6 Pilot Two 设置「仅 IPv6」，保留 6 Pilot Test 的「IPv6 优先」，取消 IPv4 上限，保存并开启青络。下面的命令各发起一次大文件测试，可比较运行前后的用量差。上表还包含普通小包测试、额外一次 IPv6 大文件测试和旧版记录。

```powershell
adb -s $emu shell am start -S -W -n cn.qingluo.probe/.Probe --es run test4 --ez bulk true
Start-Sleep -Seconds 6
adb -s $emu shell am start -S -W -n cn.qingluo.probe.second/cn.qingluo.probe.Probe --es run test6 --ez bulk true --ez bulk6 true
Start-Sleep -Seconds 6
adb -s $emu logcat -d -s PilotProbe:I | Select-String 'test4 |test6 '
```
