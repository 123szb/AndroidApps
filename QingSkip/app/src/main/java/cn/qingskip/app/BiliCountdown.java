package cn.qingskip.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.regex.Pattern;

/** Portrait Bilibili player only. The vote close button is unrelated to the ad. */
final class BiliCountdown {
    static final String PACKAGE = "tv.danmaku.bili";
    private static final Pattern PROMPT = Pattern.compile("[123]秒后将?展示广告(?:取消)?");

    private static Rect rect(AccessibilityNodeInfo n) {
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        return r;
    }

    private static boolean usable(AccessibilityNodeInfo n, int window) {
        return n != null && n.getWindowId() == window && PACKAGE.contentEquals(
                String.valueOf(n.getPackageName())) && n.isVisibleToUser() && n.isEnabled()
                && !n.isEditable();
    }

    private static String compact(CharSequence s) {
        return s == null ? "" : s.toString().replaceAll("[\\s　]+", "");
    }

    private static boolean prompt(AccessibilityNodeInfo n, Rect frame, int window) {
        if (!usable(n, window) || !(PROMPT.matcher(compact(n.getText())).matches()
                || PROMPT.matcher(compact(n.getContentDescription())).matches())) return false;
        Rect r = rect(n);
        float w = frame.width();
        float y = (r.exactCenterY() - frame.top) / frame.height();
        return !r.isEmpty() && frame.contains(r) && r.left-frame.left < .13f*w
                && r.width() >= .14f*w && r.right-frame.left <= .48f*w
                && r.height() <= .08f*frame.height() && y > .19f && y < .33f;
    }

    private static boolean atAction(Rect r, Rect frame, float x, float y) {
        return !r.isEmpty() && frame.contains(r) && r.width() <= frame.width()*.18f
                && r.height() <= frame.height()*.075f
                && Math.abs(r.exactCenterX()-x) <= frame.width()*.055f
                && Math.abs(r.exactCenterY()-y) <= frame.width()*.026f;
    }

    static String cancel(AccessibilityService service, long start) {
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null || !PACKAGE.equals(String.valueOf(root.getPackageName()))) return null;
        Rect frame = rect(root);
        if (frame.isEmpty() || frame.width() >= frame.height()) return null;
        int window = root.getWindowId();
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText("展示广告")) {
            if (!prompt(n, frame, window)) continue;
            Rect label = rect(n);
            float x = frame.left + frame.width() * (440f/1216);
            float y = label.exactCenterY();
            for (AccessibilityNodeInfo c : root.findAccessibilityNodeInfosByText("取消")) {
                if (!usable(c, window) || !atAction(rect(c), frame, x, y)
                        || !("取消".equals(compact(c.getText()))
                        || "取消".equals(compact(c.getContentDescription())))) continue;
                AccessibilityNodeInfo target = c.isClickable() ? c : c.getParent();
                if (usable(target, window) && target.isClickable()
                        && atAction(rect(target), frame, x, y) && n.refresh()
                        && prompt(n, frame, window) && label.equals(rect(n))
                        && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "bili-cancel";
            }
            // A drawn button may be missing from the tree. Only tap beside a fresh
            // countdown matching the reference layout, never on a timer alone.
            float edge = (label.right-frame.left)/(float)frame.width();
            if (!((edge >= .26f && edge <= .32f) || (edge >= .39f && edge <= .45f))
                    || Math.abs((y-frame.top)/frame.height()-680f/2688) > .035f) continue;
            AccessibilityNodeInfo active = service.getRootInActiveWindow();
            if (active == null || active.getWindowId()!=window || !frame.equals(rect(active))
                    || !PACKAGE.equals(String.valueOf(active.getPackageName()))
                    || !n.refresh() || !prompt(n, frame, window) || !label.equals(rect(n))
                    || SystemClock.uptimeMillis()-start > 200) return null;
            Path path = new Path();
            path.moveTo(x,y);
            GestureDescription tap = new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(path,0,36)).build();
            return service.dispatchGesture(tap,null,null) ? "bili-position" : null;
        }
        return null;
    }
}
