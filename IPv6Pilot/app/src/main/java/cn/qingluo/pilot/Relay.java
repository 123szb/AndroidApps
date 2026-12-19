package cn.qingluo.pilot;

import android.net.ConnectivityManager;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.Map;

final class Relay {
    static { System.loadLibrary("pilot"); }

    static native boolean start(int tun, long wifi, int slots, boolean allowUnknown, boolean prefer, long limit);
    // The first two values are blocked attempts and TUN failure. Each subsequent
    // pair is a slot's new IPv4 and IPv6 bytes since the previous read.
    static native void stats(long[] values, boolean stop, long resetLimit);
    static volatile Map<Integer,Integer> owners = Map.of();
    static volatile ConnectivityManager manager;

    // One lookup per connection. Negative slots denote IPv6-only rules.
    static int ownerSlot(int protocol, byte[] src, int sport, byte[] dst, int dport) {
        ConnectivityManager cm = manager;
        if (cm == null) return 0;
        try {
            int uid = cm.getConnectionOwnerUid(protocol,
                    new InetSocketAddress(InetAddress.getByAddress(src), sport),
                    new InetSocketAddress(InetAddress.getByAddress(dst), dport));
            return owners.getOrDefault(uid,0);
        } catch (RuntimeException | UnknownHostException ex) {
            return 0;
        }
    }
}
