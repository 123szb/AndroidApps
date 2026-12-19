#!/system/bin/sh
run() {
  input keyevent HOME
  sleep 0.45
  am start -S -W -n cn.qingskip.probe/.Probe "$@" >/dev/null
  sleep 0.95
}
for delay in 0 500; do
  for i in 1 2 3 4 5 6 7 8 9 10; do run --ei delay $delay; done
done
for i in 1 2 3 4 5; do
  input keyevent HOME
  sleep 0.55
  am start -W -n cn.qingskip.probe/.Probe >/dev/null
  sleep 1.1
done
run --es label 跳过
run --ez center true
run --es label SkipAd
run --ei delay 5300
sleep 6
