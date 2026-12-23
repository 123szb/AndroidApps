package cn.qingskip.app;

import android.accessibilityservice.AccessibilityService;
import android.content.*;
import android.graphics.Rect;
import android.os.*;
import android.util.Log;
import android.view.accessibility.*;
import java.util.regex.Pattern;

public final class SkipService extends AccessibilityService {
    private static final String TIMER = "[（(]?\\d{1,2}(?:s|秒)?[)）]?[|·,，:：]?";
    private static final Pattern LABEL = Pattern.compile(
        "(?i)(?:"+TIMER+")?(?:跳过广告|广告[|·]?跳过|skipads?|跳过|skip)(?:[|·,，:：]?"+TIMER+")?");
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String foreground = "";
    private long until, lastScan, candidateAt, startupUntil;
    private boolean late;
    private long cooldown;
    private int ctripWindow = -1;
    private int lastWindow = -1;
    private static final Pattern SPLASH = Pattern.compile("(?i).*(splash|appopenad|launchad).*activity$");
    private SharedPreferences prefs;
    private final Runnable scan = this::inspect;

    private VisualScan vision;

    boolean visualAllowed(String pkg) {
        return connected && foreground.equals(pkg) && allowed() && !pkg.equals(getPackageName())
                && !pkg.startsWith("com.android.systemui") && !pkg.equals("com.android.settings");
    }

    void visualClicked(String rule,long elapsed) {
        recordClick(rule,elapsed);
    }

    private void resetVisual() {
        if (vision!=null) vision.cancel();
    }

    private static final String MOVIE="com.dsdyC100000V260127.T150302";
    private long nextPanelCheck;
    private boolean panelPending;
    private final Runnable inspectPanel = () -> {
        panelPending=false;
        if(!connected || !prefs.getBoolean("enabled",false) || !prefs.getBoolean("app."+MOVIE,false) ||
                !prefs.getBoolean("late",false)) return;
        long start=SystemClock.uptimeMillis();
        nextPanelCheck=start+450;
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root==null || !MOVIE.equals(String.valueOf(root.getPackageName()))) return;
        java.util.List<AccessibilityNodeInfo> images=root.findAccessibilityNodeInfosByViewId(MOVIE+":id/pause_img");
        Log.d("QingSkip","panel images="+images.size()+" foreground="+MOVIE.equals(foreground));
        for(AccessibilityNodeInfo image:images){
            Rect area=bounds(image);
            if(!image.isVisibleToUser() || area.isEmpty() || !bounds(root).contains(area)) continue;
            for(AccessibilityNodeInfo close:root.findAccessibilityNodeInfosByViewId(MOVIE+":id/pause_close")){
                Rect r=bounds(close);
                if(!close.isVisibleToUser() || !close.isEnabled() || !close.isClickable() ||
                        !area.contains(r) || r.isEmpty() || r.width()>area.width()*.25 ||
                        r.height()>area.height()*.32 || r.centerX()<area.left+.7*area.width() ||
                        r.centerY()>area.top+.32*area.height()) continue;
                Log.d("QingSkip","panel target present");
                if(close.refresh() && r.equals(bounds(close)) &&
                        close.performAction(AccessibilityNodeInfo.ACTION_CLICK)){
                    nextPanelCheck=start+1200;
                    recordClick("pause-close",SystemClock.uptimeMillis()-start);
                    return;
                }
            }
        }
    };

    private long nextVideoCheck;
    private boolean pendingVideo;
    private final Runnable videoCheck = () -> {
        pendingVideo = false;
        if (!videoEnabled()) return;
        long start = SystemClock.uptimeMillis();
        nextVideoCheck = start + 120;
        String rule = BiliCountdown.cancel(this, start);
        if (rule != null) {
            nextVideoCheck = start + 900;
            recordClick(rule, SystemClock.uptimeMillis()-start);
        }
    };

    private boolean videoEnabled() {
        return BiliCountdown.PACKAGE.equals(foreground) && allowed() && prefs.getBoolean("late",false);
    }

    private void stopVideo() {
        handler.removeCallbacks(inspectPanel);
        panelPending=false;
        nextPanelCheck=0;
        handler.removeCallbacks(videoCheck);
        pendingVideo = false;
        nextVideoCheck = 0;
    }

    // Service and activity lifecycle callbacks run on the main thread.
    static boolean connected;
    static Runnable stateListener;

    private void setConnected(boolean value) {
        connected = value;
        if (stateListener != null) stateListener.run();
    }

    @Override public boolean onUnbind(Intent intent) {
        stop();
        resetVisual(); stopVideo(); setConnected(false);
        return super.onUnbind(intent);
    }

    @Override protected void onServiceConnected() {
        prefs = getSharedPreferences("skip", MODE_PRIVATE);
        if (Build.VERSION.SDK_INT>=30 && vision==null) vision=new VisualScan(this,prefs);
        setConnected(true);
    }

    private void stop() {
        until = 0;
        handler.removeCallbacks(scan);
    }

    @Override public void onInterrupt() { resetVisual(); stopVideo(); stop(); }
    @Override public void onDestroy() { if(vision!=null) vision.close(); stopVideo(); stop(); setConnected(false); super.onDestroy(); }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (prefs == null || e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        int type = e.getEventType();
        long now = SystemClock.uptimeMillis();
        boolean changed = !foreground.equals(pkg);
        boolean window = type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        boolean splash = window && lastWindow != e.getWindowId() &&
            SPLASH.matcher(String.valueOf(e.getClassName())).matches();
        if (window && changed) ctripWindow = -1;
        if (window && pkg.equals("ctrip.android.view") &&
            "ctrip.business.splash.CtripSplashActivity".equals(String.valueOf(e.getClassName())))
            ctripWindow=e.getWindowId();
        if ((window && (changed || splash || lastWindow!=e.getWindowId())) ||
                (!changed && (type==AccessibilityEvent.TYPE_VIEW_CLICKED ||
                type==AccessibilityEvent.TYPE_VIEW_SCROLLED || type==AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED))) resetVisual();
        if (!changed && (type==AccessibilityEvent.TYPE_VIEW_CLICKED ||
                type==AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED)) startupUntil=0;
        if (window) lastWindow = e.getWindowId();
        if (window && changed) stopVideo();
        if(MOVIE.equals(pkg) && prefs.getBoolean("late",false) &&
                prefs.getBoolean("enabled",false) && prefs.getBoolean("app."+pkg,false)){
            if(type==AccessibilityEvent.TYPE_VIEW_CLICKED || window){
                Log.d("QingSkip","panel event="+type);
                handler.removeCallbacks(inspectPanel);
                panelPending=true;
                handler.postDelayed(inspectPanel,220);
                handler.postDelayed(inspectPanel,1050);
            } else if(type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && !panelPending){
                panelPending=true;
                handler.postAtTime(inspectPanel,Math.max(now+60,nextPanelCheck));
            }
        }
        if (BiliCountdown.PACKAGE.equals(pkg) && (window || (!changed &&
                (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
                 type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED))) && !pendingVideo &&
                prefs.getBoolean("late",false) && prefs.getBoolean("enabled",false) &&
                prefs.getBoolean("app."+pkg,false)) {
            pendingVideo = true;
            handler.postAtTime(videoCheck, Math.max(now,nextVideoCheck));
        }
        if (changed || splash) {
            if (!window) return;
            stop();
            startupUntil=0;
            foreground = pkg;
            if(vision!=null) vision.entering();
            if (!allowed()) return;
            late = false;
            cooldown = 0;
            until = now + (isKnownStartup() ? 8000 : 5000);
            startupUntil = until;
            candidateAt = 0;
            inspect();
        } else if (now < startupUntil && now >= cooldown && allowed() &&
                (window || type==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) && until==0) {
            // Auto-scrolling carousels can interrupt the initial scan before the ad is inflated.
            late=false;
            until=startupUntil;
            handler.removeCallbacks(scan);
            handler.postAtTime(scan,Math.max(now,lastScan+90));
        } else if (now >= until && now >= cooldown && allowed() &&
                extras() && (window ||
                (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
                (e.getContentChangeTypes() & AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE) != 0))) {
            // Coalesce bursts of UI updates. No polling between changes.
            late = true;
            until = Math.max(now + 120, lastScan + 900) + 350;
            handler.removeCallbacks(scan);
            handler.postAtTime(scan, until - 350);
        } else if (now < until) {
            if (type == AccessibilityEvent.TYPE_VIEW_CLICKED ||
                (type == AccessibilityEvent.TYPE_VIEW_SCROLLED && !isKnownStartup()) ||
                type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
                stop();
            } else if (!late) {
                handler.removeCallbacks(scan);
                handler.postAtTime(scan, Math.max(now, lastScan + 45));
            }
        }
    }

    private boolean isKnownStartup() {
        return foreground.equals("com.kugou.android") || foreground.equals("com.tencent.mtt") ||
            foreground.equals("com.fingertip.saolei") || foreground.equals("com.jingdong.app.mall") ||
            foreground.equals("ctrip.android.view") || foreground.equals("com.cainiao.wireless") ||
            foreground.equals("com.tencent.android.qqdownloader");
    }

    private boolean allowed() {
        return !foreground.equals("com.android.permissioncontroller") &&
            !foreground.equals("com.google.android.permissioncontroller") &&
            !foreground.equals("com.android.packageinstaller") &&
            prefs.getBoolean("enabled",false) && prefs.getBoolean("app."+foreground,false);
    }

    private static Rect bounds(AccessibilityNodeInfo n) {
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        return r;
    }

    private static boolean plain(CharSequence text) {
        return text != null && ("跳过".equals(text.toString().trim()) ||
            "skip".equalsIgnoreCase(text.toString().trim()));
    }

    private static boolean adMarker(AccessibilityNodeInfo root) {
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText("广告")) {
            if (n.isVisibleToUser() && String.valueOf(n.getText()).trim()
                    .matches("(互动|AM|开屏|摇一摇)?广告")) return true;
        }
        return has(root,"跳转详情页或第三方应用") || has(root,"跳转至第三方应用");
    }

    // QQ Browser uses separate labels for the action and its countdown.
    private static boolean splitTimer(AccessibilityNodeInfo target) {
        if (target.getChildCount() > 4) return false;
        for (int i=0; i<target.getChildCount(); i++) {
            AccessibilityNodeInfo child = target.getChild(i);
            if (child != null && child.isVisibleToUser() && !child.isClickable() &&
                String.valueOf(child.getText()).trim().matches(TIMER)) return true;
        }
        return false;
    }

    // Ctrip dispatches touch in the splash layout but publishes no click action.
    private boolean ctripTap(AccessibilityNodeInfo n, Rect frame) {
        if (late || !foreground.equals("ctrip.android.view") || n.getWindowId()!=ctripWindow ||
            !"ctrip.android.view:id/a".equals(n.getViewIdResourceName()) ||
            !n.refresh() || !n.isVisibleToUser() || !matches(n.getText()) ||
            !String.valueOf(n.getText()).replace(" ","").contains("跳过广告") ||
            SystemClock.uptimeMillis()>=until) return false;
        Rect b=bounds(n);
        if(!corner(frame,b) || b.left<frame.left+frame.width()*.70 ||
            b.bottom>frame.top+frame.height()*.15 || b.top<frame.top+frame.height()*.045 ||
            b.width()<frame.width()*.08) return false;
        AccessibilityNodeInfo active=getRootInActiveWindow();
        if(active==null || active.getWindowId()!=ctripWindow ||
            !foreground.equals(String.valueOf(active.getPackageName()))) return false;
        android.graphics.Path path=new android.graphics.Path();
        path.moveTo(b.exactCenterX(),b.exactCenterY());
        android.accessibilityservice.GestureDescription gesture =
            new android.accessibilityservice.GestureDescription.Builder()
            .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path,0,42))
            .build();
        if(!dispatchGesture(gesture,null,null)) return false;
        return recordClick("ctrip",SystemClock.uptimeMillis()-lastScan);
    }
    static boolean explicitAd(CharSequence label) {
        if(label==null || label.length()>32) return false;
        String s=label.toString().replaceAll("[\\s\\p{Z}]+","");
        return s.matches("(?i)(?:\\d{1,2}(?:秒|s)?[|·]?)?(?:点击)?(?:跳过广告|skipads?)(?:[|·]?\\d{1,2}(?:秒|s)?)?")
                || s.matches("(?i)\\d{1,2}(?:秒|s)[|·]?点击跳过|点击跳过[|·]?\\d{1,2}(?:秒|s)");
    }

    private static boolean compact(Rect frame,Rect b) {
        return !b.isEmpty() && frame.contains(b) && b.width()<=frame.width()*.58 &&
                b.height()<=frame.height()*.16;
    }

    private boolean explicitSkip(AccessibilityNodeInfo n,Rect frame){
        if(!explicitAd(n.getText()) && !explicitAd(n.getContentDescription())) return false;
        AccessibilityNodeInfo t=n;
        for(int i=0;i<3 && t!=null && compact(frame,bounds(t));i++){
            if(t.isClickable()) return click(t,frame,"explicit");
            t=t.getParent();
            if(t!=null && t.getChildCount()>1) break;
        }
        return false;
    }

    // The advertising image and its close icon can both be clickable. Require a
    // dedicated close action in the same small container as the visible ad label.
    private boolean closeAdPanel(AccessibilityNodeInfo root,Rect frame){
        for(AccessibilityNodeInfo label:root.findAccessibilityNodeInfosByText("广告")){
            if(!label.isVisibleToUser() || !"广告".equals(String.valueOf(label.getText()).trim())) continue;
            AccessibilityNodeInfo box=label.getParent();
            if(box==null || box.isScrollable() || box.getChildCount()>8) continue;
            Rect area=bounds(box);
            if(area.isEmpty() || area.height()>frame.height()*.85 || !frame.contains(area)) continue;
            for(int i=0;i<box.getChildCount();i++){
                AccessibilityNodeInfo t=box.getChild(i);
                if(t==null || t.isEditable() || !t.isClickable()) continue;
                String id=String.valueOf(t.getViewIdResourceName());
                if(!id.matches("(?i).*/(?:iv_|btn_)?(?:pause|pause_ad|ad|advert|popup_ad)_close(?:_btn|_iv)?") &&
                        !"关闭广告".equals(String.valueOf(t.getContentDescription()))) continue;
                Rect r=bounds(t);
                if(area.contains(r) && r.width()<=area.width()*.25 && r.height()<=area.height()*.32 &&
                        r.centerX()>area.left+.70*area.width() && r.centerY()<area.top+.32*area.height() &&
                        click(t,frame,"ad-panel")) return true;
            }
        }
        return false;
    }

    private boolean click(AccessibilityNodeInfo target, Rect frame, String rule) {
        if (target == null || !target.isClickable() || !target.isEnabled() ||
            !target.isVisibleToUser() || !foreground.equals(String.valueOf(target.getPackageName())) ||
            !((rule.equals("explicit") || rule.equals("ad-panel")) ? compact(frame,bounds(target)) :
                    rule.equals("close") ? closeArea(frame,bounds(target)) : corner(frame,bounds(target))) || SystemClock.uptimeMillis() >= until) return false;
        if (!late && foreground.equals("com.kugou.android")) {
            if (candidateAt==0) candidateAt=SystemClock.uptimeMillis();
            if (SystemClock.uptimeMillis()-candidateAt < 300) return false;
        }
        long elapsed = SystemClock.uptimeMillis() - lastScan;
        if (!target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return false;
        return recordClick(rule,elapsed);
    }

    private boolean recordClick(String rule,long elapsed) {
        stop();
        if (!rule.startsWith("learned-") && !rule.startsWith("visual-")) resetVisual();
        startupUntil=0;
        cooldown = SystemClock.uptimeMillis()+3500;
        Log.i("QingSkip","scanMs="+elapsed+" rule="+rule);
        prefs.edit().putInt("count",prefs.getInt("count",0)+1).putLong("ms",elapsed).apply();
        return true;
    }

    // KuGou draws the label inside a custom View. The VIP control immediately
    // to its left is a separate action and must never receive the click.
    private boolean kugou(AccessibilityNodeInfo root, Rect frame) {
        if (!foreground.equals("com.kugou.android") || !adMarker(root)) return false;
        for (AccessibilityNodeInfo vip : root.findAccessibilityNodeInfosByText("免广告")) {
            if (!vip.isVisibleToUser() || !String.valueOf(vip.getText()).contains("VIP")) continue;
            Rect v = bounds(vip);
            AccessibilityNodeInfo group = vip;
            for (int depth=0; depth<6 && group!=null; depth++) {
                group = group.getParent();
                if (group==null || group.getChildCount()>16) break;
                for (int i=0; i<group.getChildCount(); i++) {
                    AccessibilityNodeInfo item = group.getChild(i);
                    if (item==null || !item.isClickable() || item.getChildCount()!=1 ||
                        !"android.widget.FrameLayout".contentEquals(String.valueOf(item.getClassName()))) continue;
                    Rect b = bounds(item);
                    if (b.left<v.right || b.left-v.right>frame.width()*.12 ||
                        b.right<frame.right-frame.width()*.05 || b.width()>frame.width()*.25 ||
                        Math.abs(b.bottom-v.bottom)>v.height()*.4 || b.bottom>frame.top+frame.height()*.16) continue;
                    AccessibilityNodeInfo drawing = item.getChild(0);
                    if (drawing==null || !"android.view.View".equals(String.valueOf(drawing.getClassName())) ||
                        !drawing.isVisibleToUser() || !b.contains(bounds(drawing)) ||
                        Math.abs(bounds(drawing).centerY()-v.centerY())>v.height()*.45) continue;
                    if (click(item,frame,"kugou")) return true;
                }
            }
        }
        return false;
    }

    // Sweep World draws a round button directly above the lower-left ad tag.
    private boolean mineSkip(AccessibilityNodeInfo root, Rect frame) {
        if (!foreground.equals("com.fingertip.saolei")) return false;
        for (AccessibilityNodeInfo tag : root.findAccessibilityNodeInfosByText("广告")) {
            Rect mark = bounds(tag);
            if (!tag.isVisibleToUser() || !String.valueOf(tag.getText()).trim().matches("(AM)?广告") ||
                mark.centerX()>frame.left+frame.width()*.18 || mark.centerY()<frame.top+frame.height()*.85) continue;
            java.util.ArrayDeque<AccessibilityNodeInfo> queue = new java.util.ArrayDeque<>();
            queue.add(root);
            for(int k=0; k<70 && !queue.isEmpty(); k++){
                AccessibilityNodeInfo item=queue.remove();
                for (int j=0;j<item.getChildCount() && j<25;j++){
                    AccessibilityNodeInfo c=item.getChild(j);
                    if(c!=null && bounds(c).bottom>frame.top+frame.height()*.78) queue.add(c);
                }
                if (!"android.view.View".equals(String.valueOf(item.getClassName())) ||
                    !item.isClickable() || item.getChildCount()!=0) continue;
                Rect r=bounds(item);
                if(r.width()<frame.width()*.065 || r.width()>frame.width()*.16 ||
                       Math.abs(r.width()-r.height())>r.width()*.12 ||
                       Math.abs(r.centerX()-frame.left-frame.width()*.096)>frame.width()*.035 ||
                       Math.abs(r.centerY()-frame.top-frame.height()*.898)>frame.height()*.04 ||
                       item.getText()!=null || item.getContentDescription()!=null ||
                       r.bottom>mark.top || mark.top-r.bottom>r.height()*2) continue;
                if(click(item,frame,"mine")) return true;
            }
        }
        return false;
    }
    private static final Pattern DISMISS = Pattern.compile("关闭|关闭弹窗|[×✕✖X]|暂不(开启|领取)?|以后再说|下次再说|不了，谢谢");
    private static final Pattern OFFER = Pattern.compile(".*(立即领取|一键领取|立即领券|领取红包|红包待领取|收下红包|立即抢券|马上领取|领券包|领取优惠券).*");

    private boolean dismissOffer(AccessibilityNodeInfo root, Rect frame) {
        if (!prefs.getBoolean("offers",false) || foreground.startsWith("com.android.") ||
            foreground.startsWith("com.google.android.permissioncontroller")) return false;
        for (String word : new String[]{"悬浮窗","领","红包","抢券"}) {
            int count=0;
            for (AccessibilityNodeInfo anchor : root.findAccessibilityNodeInfosByText(word)) {
                if (++count>12) break;
                if (!anchor.isVisibleToUser() || anchor.isEditable()) continue;
                String title=String.valueOf(anchor.getText()).trim();
                boolean floating=title.contains("悬浮窗") && title.contains("开启");
                if (!floating && !OFFER.matcher(title).matches()) continue;
                Rect a=bounds(anchor);
                if (a.centerY()<frame.top+frame.height()*.18 || a.centerY()>frame.top+frame.height()*.83) continue;
                AccessibilityNodeInfo group=anchor;
                for(int depth=0;depth<5;depth++) {
                    group=group.getParent();
                    if(group==null || group.isScrollable() || group.getChildCount()>12) break;
                    if(bounds(group).height()<frame.height()*.18) continue;
                    for(int j=0;j<group.getChildCount();j++) {
                        AccessibilityNodeInfo button=group.getChild(j);
                        if(button==null || !button.isClickable() || button.isEditable()) continue;
                        Rect b=bounds(button);
                        if (!closeArea(frame,b)) continue;
                        boolean named=DISMISS.matcher(String.valueOf(button.getText())).matches() ||
                            DISMISS.matcher(String.valueOf(button.getContentDescription())).matches();
                        // PDD puts the unlabeled X in a sibling of the white dialog panel.
                        boolean pdd=foreground.equals("com.xunmeng.pinduoduo") &&
                            title.equals("开启直播悬浮窗") && group.getChildCount()==2 &&
                            button.getText()==null && button.getContentDescription()==null &&
                            button.getChildCount()==1 && b.width()<frame.width()*.11 &&
                            Math.abs(b.width()-b.height())<b.width()*.15 &&
                            b.left>a.right && b.bottom<=a.top && a.top-b.bottom<b.height() &&
                            has(group,"去开启");
                        if ((named || pdd) && click(button,frame,"close")) return true;
                    }
                }
            }
        }
        return false;
    }
    private boolean extras() {
        return prefs.getBoolean("offers",false) || prefs.getBoolean("late",false) || prefs.getBoolean("member",false)
            || prefs.getBoolean("reward",false);
    }

    private static boolean closeArea(Rect frame, Rect r) {
        if (r.isEmpty() || !frame.contains(r) || r.width()>frame.width()*.29 ||
            r.height()>frame.height()*.13) return false;
        float x=(r.exactCenterX()-frame.left)/frame.width();
        float y=(r.exactCenterY()-frame.top)/frame.height();
        return ((x>.72 || x<.28) && y<.4) || (x>.38 && x<.62 && y>.58);
    }

    private static boolean has(AccessibilityNodeInfo root,String query) {
        for (AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByText(query))
            if (n.isVisibleToUser() && !n.isEditable()) return true;
        return false;
    }

    private static final Pattern CLOSE = Pattern.compile("(?i)关闭(广告|弹窗|视频)?|跳过视频|[×✕✖X]|close|暂不开通|暂不购买");
    private static final Pattern CLOSE_ID = Pattern.compile("(?i).*/(?:iv_|btn_|img_)?(?:ad_|popup_|dialog_|vip_)?close(?:_btn|_icon|_ad|_view|_iv)?");

    private static boolean promotion(AccessibilityNodeInfo scope) {
        return has(scope,"开通会员") || has(scope,"立即开通") || has(scope,"续费会员") ||
            has(scope,"会员专享") || has(scope,"开通VIP");
    }

    // Avoid closing an unrelated toolbar if a promotion is elsewhere in the feed.
    private static boolean nearby(AccessibilityNodeInfo button, boolean member, boolean ad, boolean reward) {
        AccessibilityNodeInfo group=button;
        for (int i=0;i<3;i++) {
            group=group.getParent();
            if (group==null || group.getChildCount()>12 || group.isScrollable()) return false;
            if ((member && promotion(group)) || (ad && adMarker(group)) ||
                (reward && (has(group,"奖励") || has(group,"激励视频") || has(group,"领取金币")))) return true;
        }
        return false;
    }

    // A standalone X is only meaningful with promotion evidence in the same window.
    private boolean closePopup(AccessibilityNodeInfo root, Rect frame, boolean reward) {
        boolean member=prefs.getBoolean("member",false) && promotion(root);
        boolean ad=prefs.getBoolean("late",false) && (adMarker(root) || has(root,"关闭广告"));
        if (!member && !ad && !reward) return false;
        if (has(root,"放弃奖励") || has(root,"确认退出") || has(root,"是否放弃") ||
            has(root,"继续观看") || has(root,"保存修改") || has(root,"确认支付")) return false;
        java.util.ArrayDeque<AccessibilityNodeInfo> nodes=new java.util.ArrayDeque<>();
        nodes.add(root);
        for (int count=0; count<90 && !nodes.isEmpty(); count++) {
            AccessibilityNodeInfo n=nodes.remove();
            if(!n.isVisibleToUser() || n.isEditable()) continue;
            String text=String.valueOf(n.getText()).trim();
            String desc=String.valueOf(n.getContentDescription()).trim();
            String id=String.valueOf(n.getViewIdResourceName());
            boolean byId=CLOSE_ID.matcher(id).matches() && n.getText()==null && n.getContentDescription()==null;
            if (CLOSE.matcher(text).matches() || CLOSE.matcher(desc).matches() || byId) {
                AccessibilityNodeInfo t=n.isClickable()?n:n.getParent();
                // A vote in the player can coexist with a separate ad below it.
                if (BiliCountdown.PACKAGE.equals(foreground) && t!=null &&
                        bounds(t).centerY() < frame.top+frame.height()*.30f &&
                        !"关闭广告".equals(text) && !"关闭广告".equals(desc)) continue;
                if(t!=null && closeArea(frame,bounds(t)) &&
                    (t==n || t.getChildCount()==1) &&
                    ((ad && ("关闭广告".equals(text) || "关闭广告".equals(desc))) ||
                        nearby(t,member,ad,reward)) && click(t,frame,"close")) return true;
            }
            for(int j=0;j<n.getChildCount() && nodes.size()<90;j++){
                AccessibilityNodeInfo c=n.getChild(j);
                if(c!=null) nodes.add(c);
            }
        }
        return false;
    }
    private boolean jdSkip(AccessibilityNodeInfo target, Rect frame) {
        Rect b=bounds(target);
        return foreground.equals("com.jingdong.app.mall") &&
            "com.jingdong.app.mall:id/b22".equals(target.getViewIdResourceName()) &&
            b.left>frame.left+frame.width()*.74 && b.bottom<frame.top+frame.height()*.16 &&
            plain(target.getContentDescription());
    }

    // Some splash layouts expose the label several levels below the action.
    private static AccessibilityNodeInfo buttonFor(AccessibilityNodeInfo n, Rect frame) {
        for(int depth=0;depth<5 && n!=null;depth++,n=n.getParent()) {
            if (!corner(frame,bounds(n))) return null;
            if (n.isClickable()) return n;
            if (n.getChildCount()>4) return null;
        }
        return null;
    }
    private static final Pattern SKIP_ID=Pattern.compile(
            "(?i).*/(?:(?:btn|iv|tv|view)_)?(?:(?:splash|ad|advert)_?skip|skip_?(?:ad|advert))(?:_btn|_view|_button)?");

    // Some ad SDKs expose only an icon with an explicit skip-ad resource ID.
    private boolean skipIcon(AccessibilityNodeInfo root,Rect frame) {
        java.util.ArrayDeque<AccessibilityNodeInfo> queue=new java.util.ArrayDeque<>();
        queue.add(root);
        for(int i=0;i<60 && !queue.isEmpty();i++){
            AccessibilityNodeInfo n=queue.remove();
            if(!n.isVisibleToUser() || n.isEditable()) continue;
            if(SKIP_ID.matcher(String.valueOf(n.getViewIdResourceName())).matches() &&
                    n.getText()==null && n.getContentDescription()==null && corner(frame,bounds(n)) &&
                    click(buttonFor(n,frame),frame,"skip-id")) return true;
            for(int j=0;j<n.getChildCount() && queue.size()<60;j++){
                AccessibilityNodeInfo c=n.getChild(j);
                if(c!=null) queue.add(c);
            }
        }
        return false;
    }

    private void inspect() {
        lastScan = SystemClock.uptimeMillis();
        if (lastScan >= until || !allowed() || (late && !extras())) { stop(); return; }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && foreground.equals(String.valueOf(root.getPackageName()))) {
            Rect frame = bounds(root);
            boolean reward = has(root,"激励视频") || has(root,"观看视频获得奖励") ||
                has(root,"放弃奖励") || (has(root,"奖励") && (has(root,"视频") || has(root,"观看"))) ||
                (has(root,"领取金币") && has(root,"视频"));
            if (reward && (!prefs.getBoolean("reward",false) ||
                !(has(root,"观看") || has(root,"视频") || adMarker(root)) ||
                has(root,"放弃") || has(root,"继续观看"))) {
                if (late) stop();
                return;
            }
            if (prefs.getBoolean("late",false) && closeAdPanel(root,frame)) return;
            if (!late && mineSkip(root,frame)) return;
            for (String keyword : new String[]{"跳过","skip"}) {
                for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(keyword)) {
                    if (!n.isVisibleToUser() || !n.isEnabled() || n.isEditable()) continue;
                    if ((!late || prefs.getBoolean("late",false)) && explicitSkip(n,frame)) return;
                    AccessibilityNodeInfo target = buttonFor(n,frame);
                    if (target==null && ctripTap(n,frame)) return;
                    if (target==null || !corner(frame,bounds(target)) || (target!=n && target.getChildCount()>4)) continue;
                    if (jdSkip(target,frame) && click(target,frame,"jd")) return;
                    if (late && !reward) {
                        if (!prefs.getBoolean("late",false)) continue;
                        boolean explicit = String.valueOf(n.getText()).contains("跳过广告") ||
                            String.valueOf(n.getContentDescription()).contains("跳过广告") || splitTimer(target);
                        if (!explicit || !adMarker(root)) continue;
                    }
                    if (matches(n.getText()) || matches(n.getContentDescription())) {
                        if (click(target,frame,"label")) return;
                    } else if ((plain(n.getText()) || plain(n.getContentDescription())) &&
                        bounds(target).width()<frame.width()*.32 &&
                        (splitTimer(target) || adMarker(root)) && click(target,frame,"context")) return;
                }
            }
            if (!late && kugou(root,frame)) return;
            if (dismissOffer(root,frame)) return;
            if (extras() && closePopup(root,frame,reward)) return;
            boolean marked=(!late || prefs.getBoolean("late",false)) && adMarker(root);
            if (marked && skipIcon(root,frame)) return;
            if (vision!=null && prefs.getBoolean("visual",false))
                vision.consider(foreground,root.getWindowId(),frame,late,marked);
        }
        if (late) { stop(); return; }
        // Back up content events when the first window event precedes layout.
        if (SystemClock.uptimeMillis()+350 < until) handler.postDelayed(scan,350);
    }

    static boolean matches(CharSequence text) {
        if (text == null || text.length()>32) return false;
        String s = text.toString().replaceAll("[\\s\\p{Z}]+","");
        return !s.equals("跳过") && !s.equalsIgnoreCase("skip") && LABEL.matcher(s).matches();
    }

    static boolean corner(Rect frame, Rect b) {
        if (b.isEmpty() || !frame.contains(b) || b.width()>frame.width()*.45 ||
            b.height()>frame.height()*.15) return false;
        float x = (b.exactCenterX()-frame.left)/frame.width();
        float y = (b.exactCenterY()-frame.top)/frame.height();
        return (x<.28 || x>.72) && (y<.25 || y>.75);
    }
}







