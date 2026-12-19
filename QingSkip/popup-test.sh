#!/system/bin/sh
# On a dedicated emulator select the probe in QingSkip and turn on all 4 options.
run() {
    input keyevent HOME
    sleep .5
    am start -S -n cn.qingskip.probe/.Probe --es label "$1" --es message "$2" --ez ad true --ei delay 6300 >/dev/null
    sleep 8
    echo "$1 / $2 expected click=$3"
    logcat -d -s SkipProbe:I QingSkip:I | tail -3
}
run 关闭 广告 yes
run × 立即开通会员 yes
run 关闭 观看视频获得奖励 yes
run 关闭 普通页面 no
run 关闭 是否放弃奖励 no
run 跳过广告 广告 yes
run 跳过 普通页面 no
run × 立即领取优惠券 yes
run 去开启 开启直播悬浮窗 no
run 立即领取 立即领取优惠券 no
run 关闭 关闭文档 no
