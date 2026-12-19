package cn.qingluo.pilot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.VpnService;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.widget.Toast;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.Set;

public final class PilotService extends VpnService {
    static final String STOP = "cn.qingluo.pilot.STOP";
    static volatile boolean enabled, connected;
    static volatile long blocks;
    static volatile String lastError;
    private static final String CHANNEL = "running";
    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private Network active;
    private boolean listening;
    private LocalDate day;
    private final List<String> slotNames = new ArrayList<>();
    private long[] sampleBytes;
    private int ticks;
    private boolean hasV6;

    private final ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) { changed(); }
        @Override public void onLost(Network n) { changed(); }
        @Override public void onLinkPropertiesChanged(Network n, LinkProperties lp) { changed(); }
        @Override public void onCapabilitiesChanged(Network n, android.net.NetworkCapabilities nc) { changed(); }
        private void changed() {
            if (enabled) {
                main.removeCallbacks(syncNetwork);
                main.postDelayed(syncNetwork, 350);
            }
        }
    };

    private final Runnable syncNetwork = this::sync;
    private final Runnable sample = new Runnable() {
        @Override public void run() {
            if (!enabled) return;
            if (connected && !save(false)) {
                fail("网络转发中断，已恢复系统联网");
                return;
            }
            if (++ticks % 5 == 0) {
                sync();
                if (enabled) notifyStatus();
            }
            if (enabled) main.postDelayed(this, 1000);
        }
    };

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || STOP.equals(intent.getAction())) {
            end();
            return START_NOT_STICKY;
        }
        if (enabled) return START_NOT_STICKY;
        prefs = Prefs.of(this);
        lastError = null;
        blocks = 0;
        enabled = true;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "运行状态", NotificationManager.IMPORTANCE_LOW));
        startForeground(6, notification());
        try {
            getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(callback, main);
            listening = true;
            sync();
            if (enabled) main.post(sample);
        } catch (RuntimeException e) {
            fail("无法启动，请检查 Wi-Fi 和 VPN 授权");
        }
        return START_NOT_STICKY;
    }

    private void sync() {
        if (!enabled) return;
        Network wifi = Prefs.wifi(this);
        boolean six = Prefs.hasIPv6(this,wifi);
        if (active != null && active.equals(wifi) && six == hasV6) return;
        if (connected) disconnect();
        if (wifi == null) {
            if (prefs.getBoolean("resume", false)) notifyStatus();
            else fail("Wi-Fi 已断开，青络已停止，应用恢复系统联网");
            return;
        }
        try {
            if (VpnService.prepare(this) != null) {
                fail("VPN 授权已失效，请重新开启");
                return;
            }
            establishWifi(wifi, six);
        } catch (IOException | RuntimeException | LinkageError e) {
            fail("未能建立本地 VPN，请检查授权和 Wi-Fi");
        }
    }

    private void establishWifi(Network wifi, boolean six) throws IOException {
        boolean only = prefs.getBoolean("only", false);
        Set<String> strict = prefs.getStringSet("strict", Set.of());
        Map<Integer,TreeSet<String>> groups = new HashMap<>();
        Builder builder = new Builder().setSession("青络").setMtu(1500)
                .setConfigureIntent(openApp()).setMetered(false)
                .setUnderlyingNetworks(new Network[]{wifi})
                .addAddress("10.83.0.1", 30).addAddress("fd83:11::1", 128)
                .addDnsServer("10.83.0.2").addRoute("0.0.0.0", 0).addRoute("::", 0);
        for (String app : Prefs.apps(prefs)) {
            if (app.equals(getPackageName())) continue;
            try {
                int uid = getPackageManager().getApplicationInfo(app, 0).uid;
                builder.addAllowedApplication(app);
                groups.computeIfAbsent(uid, key -> new TreeSet<>()).add(app);
            } catch (PackageManager.NameNotFoundException ignored) { }
        }
        if (groups.isEmpty()) {
            fail("请先选择要管理的应用");
            return;
        }
        slotNames.clear();
        slotNames.add(Traffic.UNKNOWN);
        Map<Integer,Integer> slots = new HashMap<>();
        boolean allowUnknown = true;
        for (Map.Entry<Integer,TreeSet<String>> group : groups.entrySet()) {
            boolean restricted = only || group.getValue().stream().anyMatch(strict::contains);
            if (restricted) allowUnknown = false;
            int i = slotNames.size();
            slotNames.add(String.join("+",group.getValue()));
            slots.put(group.getKey(),restricted ? -i : i);
        }
        sampleBytes = new long[2+slotNames.size()*2];
        Relay.manager = getSystemService(ConnectivityManager.class);
        Relay.owners = Map.copyOf(slots);
        initDay(LocalDate.now());
        try (ParcelFileDescriptor tunnel = builder.establish()) {
            if (tunnel == null || !Relay.start(tunnel.getFd(), wifi.getNetworkHandle(), slotNames.size(), allowUnknown,
                    six && prefs.getBoolean("smart", true), remaining())) {
                throw new IOException("TUN");
            }
            active = wifi;
            hasV6 = six;
            connected = true;
        }
        notifyStatus();
    }

    private void initDay(LocalDate date) {
        day = date;
        SharedPreferences.Editor remove = prefs.edit();
        for (String key : prefs.getAll().keySet()) {
            if ((key.endsWith("/4") || key.endsWith("/6")) &&
                    key.compareTo(date.minusDays(6).toString()) < 0) remove.remove(key);
        }
        remove.apply();
    }

    private long remaining() {
        long mb = prefs.getLong("mb", 0);
        return mb == 0 ? -1 : Math.max(0, mb * 1048576L - Prefs.used(prefs,day,4));
    }

    private boolean save(boolean finish) {
        LocalDate now = LocalDate.now();
        boolean midnight = !day.equals(now);
        long limit = prefs.getLong("mb", 0) * 1048576L;
        long reset = limit == 0 ? -1 : Math.max(0, limit - Prefs.used(prefs, now, 4));
        Relay.stats(sampleBytes,finish,midnight ? reset : -2);
        blocks = sampleBytes[0];
        Traffic.save(prefs,day,slotNames,sampleBytes);
        if (midnight) initDay(now);
        return sampleBytes[1] == 0;
    }

    private PendingIntent openApp() {
        return PendingIntent.getActivity(this, 6, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification notification() {
        LocalDate today = LocalDate.now();
        String text = connected ? "IPv6  " + Prefs.bytes(Prefs.used(prefs, today, 6)) +
                "    IPv4  " + Prefs.bytes(Prefs.used(prefs, today, 4)) : "选中的应用当前使用系统网络";
        Intent stop = new Intent(this, PilotService.class).setAction(STOP);
        long cap = prefs.getLong("mb",0)*1048576L;
        String title=cap>0 && Prefs.used(prefs,today,4)>=cap ? "今日 IPv4 已达上限，仍可使用 IPv6" : "青络正在管理 Wi-Fi 流量";
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_status)
                .setContentTitle(connected ? title : "青络正在等待 Wi-Fi")
                .setContentText(text).setContentIntent(openApp())
                .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
                .addAction(new Notification.Action.Builder(null, "停止",
                        PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_IMMUTABLE)).build())
                .build();
    }

    private void notifyStatus() {
        getSystemService(NotificationManager.class).notify(6, notification());
    }

    private void disconnect() {
        if (connected) {
            save(true);
            connected = false;
            active = null;
            Relay.manager = null;
            Relay.owners = Map.of();
        }
    }
    private void end() {
        enabled = false;
        main.removeCallbacksAndMessages(null);
        if (listening) {
            getSystemService(ConnectivityManager.class).unregisterNetworkCallback(callback);
            listening = false;
        }
        disconnect();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
    private void fail(String s) {
        lastError = s;
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
        end();
    }
    @Override public void onRevoke() { main.post(this::end); }
    @Override public void onDestroy() { if (enabled) end(); super.onDestroy(); }
}
