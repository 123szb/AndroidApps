package cn.qingluo.pilot;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.LinkProperties;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

final class Prefs {
    static SharedPreferences of(Context c) {
        return c.getSharedPreferences("pilot", Context.MODE_PRIVATE);
    }

    static Set<String> apps(SharedPreferences p) {
        return new HashSet<>(p.getStringSet("apps", Set.of()));
    }

    static Network wifi(Context context) {
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        Network n = cm.getActiveNetwork();
        NetworkCapabilities a = cm.getNetworkCapabilities(n);
        return a != null && a.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                && a.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                && a.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ? n : null;
    }

    static long used(SharedPreferences p, LocalDate day, int ip) {
        return p.getLong(day.toString() + "/" + ip, 0);
    }

    static boolean hasIPv6(Context context,Network n){
        if(n==null)return false;
        LinkProperties lp=context.getSystemService(ConnectivityManager.class).getLinkProperties(n);
        return lp!=null && lp.getRoutes().stream().anyMatch(r->r.isDefaultRoute()
                && r.getDestination().getAddress() instanceof java.net.Inet6Address);
    }

    static String bytes(long n) {
        if (n < 1024) return n + " B";
        if (n < 1048576) return String.format(Locale.ROOT, "%.1f KB", n / 1024d);
        if (n < 1073741824) return String.format(Locale.ROOT, "%.1f MB", n / 1048576d);
        return String.format(Locale.ROOT, "%.2f GB", n / 1073741824d);
    }

    static String percentage(long six, long four) {
        if(six+four==0) return "—";
        double share=100d*six/(six+four);
        if(six>0 && share<0.05) return "<0.1%";
        if(four>0 && share>=99.95) return ">99.9%";
        return String.format(Locale.ROOT,"%.1f%%",share);
    }
}
