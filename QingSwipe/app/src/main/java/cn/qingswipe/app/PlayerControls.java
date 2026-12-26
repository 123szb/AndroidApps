package cn.qingswipe.app;

import android.graphics.Rect;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;

/** Read standard Android player semantics first, including custom views exposing a range. */
final class PlayerControls {
    final Rect frame = new Rect(), track = new Rect();
    float value = -1;
    boolean paused, replay, editable, video, playing, videoSurface, pager, social;
    String pkg;
    int windowId, duration, count;
    private final Rect bounds = new Rect();

    static PlayerControls read(Context context, AccessibilityNodeInfo root) {
        PlayerControls p = new PlayerControls();
        p.pkg = String.valueOf(root.getPackageName());
        p.windowId = root.getWindowId();
        root.getBoundsInScreen(p.frame);
        if (p.frame.width() >= p.frame.height() || p.frame.height() < context.getResources().getDisplayMetrics().heightPixels * .72f)
            return p;
        // Android performs the label lookup inside the player process, avoiding a full tree walk.
        p.match(root, "进度");
        p.match(root, "暂停视频");
        p.match(root, "播放视频");
        p.match(root, "重播");
        if (!p.video || p.track.isEmpty()) p.visit(root, 0);
        boolean hasProgress = p.value >= 0 || !p.track.isEmpty();
        if (hasProgress && (p.videoSurface || (p.pager && p.social))) p.video = true;
        if (hasProgress && !p.video && p.playing && Build.VERSION.SDK_INT >= 26) {
            try {
                p.video = context.getPackageManager().getApplicationInfo(p.pkg, 0).category
                        == ApplicationInfo.CATEGORY_VIDEO;
            } catch (PackageManager.NameNotFoundException ignored) {}
        }
        return p;
    }

    private void match(AccessibilityNodeInfo root, String text) {
        List<AccessibilityNodeInfo> items = root.findAccessibilityNodeInfosByText(text);
        for (AccessibilityNodeInfo n : items) {
            inspect(n);
            n.recycle();
        }
    }

    private void visit(AccessibilityNodeInfo node, int depth) {
        if (depth > 32 || ++count > 360) return;
        inspect(node);
        for (int i = 0; i < node.getChildCount() && count < 360; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            visit(child, depth + 1);
            child.recycle();
        }
    }

    private void inspect(AccessibilityNodeInfo node) {
        if (!node.isVisibleToUser() || !pkg.equals(String.valueOf(node.getPackageName()))) return;
        if (node.isPassword() || node.isEditable() && node.isFocused()) editable = true;
        if (node.isPassword() || node.isEditable()) return;
        node.getBoundsInScreen(bounds);
        int w = frame.width(), h = frame.height();
        if (w < 1 || !Rect.intersects(bounds, frame)) return;
        CharSequence desc = node.getContentDescription();
        String cls = String.valueOf(node.getClassName());
        if (bounds.width() >= w * .75f && bounds.height() >= h * .55f) {
            String id = String.valueOf(node.getViewIdResourceName()).toLowerCase(java.util.Locale.ROOT);
            if (cls.contains("Pager")) pager = true;
            if (cls.endsWith("VideoView") || cls.endsWith("PlayerView") || cls.endsWith("SurfaceView")
                    || cls.endsWith("TextureView") || id.contains("video") || id.contains("player")) videoSurface = true;
        }
        if (node.isClickable() && desc != null && desc.length() <= 24) {
            String s = desc.toString().trim();
            String en = s.toLowerCase(java.util.Locale.ROOT);
            if (s.startsWith("暂停视频") || s.startsWith("播放视频") || s.equals("全屏播放")
                    || en.startsWith("pause video") || en.startsWith("play video")) video = true;
            if (s.startsWith("暂停") || en.startsWith("pause")) playing = true;
            if (s.startsWith("点赞") || s.startsWith("评论") || en.startsWith("like")) social = true;
            if (s.startsWith("播放视频") || s.equals("播放") || en.equals("play") || en.startsWith("play video")) paused = true;
            if (s.startsWith("重新播放") || s.startsWith("重播") || s.equalsIgnoreCase("Replay")) replay = true;
        }
        if (bounds.centerY() < frame.top + h * .47f) return;
        AccessibilityNodeInfo.RangeInfo r = node.getRangeInfo();
        boolean slider = cls.endsWith("SeekBar") || cls.endsWith("Slider") || cls.endsWith("ProgressBar")
                || desc != null && (desc.toString().contains("进度条") || desc.toString().contains("播放进度"));
        if ((r != null || slider) && bounds.width() >= w * .52f && bounds.height() <= h * .14f) {
            if (track.isEmpty() || bounds.width() >= track.width()) {
                track.set(bounds);
                if (r != null && r.getMax() > r.getMin()) {
                    float pos = (r.getCurrent() - r.getMin()) / (r.getMax() - r.getMin());
                    if (pos >= 0 && pos <= 1) value = pos;
                }
            }
        }
        if (value < 0 || value == 0) {
            int[] times = PlaybackTracker.times(node.getText());
            if (times == null) times = PlaybackTracker.times(desc);
            if (times == null && Build.VERSION.SDK_INT >= 30) times = PlaybackTracker.times(node.getStateDescription());
            if (times != null) {
                duration = times[1];
                value = times[0] / (float) duration;
            }
        }
    }
}
