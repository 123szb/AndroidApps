# 青络 1.0 测试记录

测试使用 Android 16（API 36）Google Play x86-64 模拟器和本机双栈回显服务。测试应用与青络是两个独立 APK，没有在用户真机上安装或运行。模拟器内正式安装的 APK 和[交付文件](../青络-1.0.apk)的 SHA-256 一致。

```text
E1CE0089F39D88347AAA29F1E27A417972417A99E36B79D5206F188FFED2F24F
```

## 结果

| 场景 | 实际结果 |
| --- | --- |
| 新装与授权 | 已通过选应用、保存、初次说明、Android VPN 授权与通知授权 |
| 优先模式下的直接地址 | IPv4、IPv6 各自的 TCP 和 UDP 均收到 pong:ping |
| DNS 及 HTTPS | 使用系统直连、启用青络优先模式分别访问 example.com，均返回 HTTP 200 |
| 仅 IPv6 | IPv6 的 TCP 与 UDP 均收到回复。IPv4 的 TCP 连接失败，UDP 等待超时 |
| 独立规则 | 两个应用使用不同规则。测试应用使用优先模式时四项均可用，单独切换为仅 IPv6 时只收到 IPv6 回复 |
| 未选应用 | 另一个应用纳入管理时，测试应用不经过 VPN，四项均可用 |
| 1 MB 共享额度 | 在已用少量额度后请求 1,200,000 字节，实际收到剩余的 1,048,305 字节，首页提示达到上限。下一组 IPv4 连接被阻止，IPv6 正常 |
| 断开并重连 Wi-Fi | 勾选等待功能后，断开时显示等待并移除隧道路由，重新连接后自动恢复。耗尽的 IPv4 额度没有被重置 |
| 停止 | 首页与通知栏均能停止。测试应用重新使用系统连接，IPv4 和 IPv6 各自的 TCP、UDP 均收到回复 |
| 双栈域名策略 | 在本机和模拟器运行 Go 测试，使用受控的 A、AAAA 应答与真实双栈回环套接字。IPv6 优先、IPv6 失败后回落、严格模式不回落、慢连接取消、缓存过期处理均通过 |
| 并发限额 | 80 个并发任务共享 100,001 字节，累计放行恰好 100,001 字节。IPv6 不受影响 |
| 交付检查 | Android Lint 未发现问题，Go 测试和 go vet 通过，APK 签名与 16 KB 对齐检查通过 |

没有用实际校园网账单测量节省比例。没有验证红魔系统对青络的后台限制、真实视频 CDN、QUIC 的持续播放、跨午夜长连接、所有 Android 版本或所有厂商。模拟器里测试的 IPv6 地址指向电脑回环服务，不能代表公网 IPv6 质量。

## 重复测试

以下操作只针对自己新建的 Android Studio 测试模拟器。关闭其他安卓设备连接或明确指定该模拟器的 adb 序列号。测试应用使用安卓模拟器主机别名 `10.0.2.2` 和 `fec0::2`，端口 18761。测试服务仅绑定电脑的 IPv4、IPv6 回环地址，不提供文件访问。

在工程目录执行以下 PowerShell 命令。

```powershell
$env:JAVA_HOME = 'D:\androidstudio\jbr'
$go = "$env:LOCALAPPDATA\Android\GoPilot\go\bin\go.exe"
Push-Location engine
& $go test -v ./...
& $go vet ./...
Pop-Location
.\gradlew.bat -PwithProbe :probe:assembleDebug :app:assembleRelease :app:lintRelease
```

在另一个终端运行 `python test\echo.py`，保持终端开启。脚本使用 Python 3 标准库，45 分钟后自动结束。按 Ctrl+C 可提前停止。

```powershell
adb devices
$emu = 'emulator-5586'  # 替换成新建的模拟器序列号
adb -s $emu install -r .\青络-1.0.apk
adb -s $emu install -r .\probe\build\outputs\apk\debug\probe-debug.apk
```

在模拟器中勾选「6 Pilot Test」，保存并选择测试策略，启动青络并允许本地 VPN。随后运行下面的命令。每轮更换 run 的标签，避免与上一次日志混淆。

```powershell
adb -s $emu shell am start -S -W -n cn.qingluo.probe/.Probe --es run check01
Start-Sleep -Seconds 6
adb -s $emu logcat -d -s PilotProbe:I | Select-String 'check01'
```

加上 `--ez bulk true` 可测试 1,200,000 字节的 IPv4 下载，加上 `--ez web true` 可额外发起一次到 example.com 的 HTTPS HEAD 请求。应用权限确认只需首次进行。切换策略前先停止青络。
