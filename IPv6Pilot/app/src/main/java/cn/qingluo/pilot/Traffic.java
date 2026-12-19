package cn.qingluo.pilot;

import android.content.SharedPreferences;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A package (or sorted group of packages sharing a UID) identifies a row across restarts. */
final class Traffic {
    static final String UNKNOWN = "?";
    static final String LEGACY = "#";

    record Bytes(long four, long six) {
        static final Bytes ZERO = new Bytes(0, 0);
        long total() { return four + six; }
        Bytes plus(Bytes other) { return new Bytes(four + other.four, six + other.six); }
    }

    // The service is the sole writer. Both totals and rows come from the same
    // successful writes and are published with a single SharedPreferences edit.
    static void save(SharedPreferences prefs, LocalDate day, List<String> slots, long[] delta) {
        long four = 0, six = 0;
        SharedPreferences.Editor edit = null;
        for (int i = 0; i < slots.size(); i++) {
            long n4 = delta[2 + i*2], n6 = delta[3 + i*2];
            if (n4 == 0 && n6 == 0) continue;
            if (edit == null) edit = prefs.edit();
            String prefix = day + "/app/" + slots.get(i);
            add(prefs, edit, prefix + "/4", n4);
            add(prefs, edit, prefix + "/6", n6);
            four += n4;
            six += n6;
        }
        if (edit == null) return;
        add(prefs, edit, day + "/4", four);
        add(prefs, edit, day + "/6", six);
        edit.apply();
    }

    private static void add(SharedPreferences p, SharedPreferences.Editor e, String key, long n) {
        if (n > 0) e.putLong(key, p.getLong(key, 0) + n);
    }

    static Bytes total(SharedPreferences p, LocalDate day) {
        return new Bytes(Prefs.used(p, day, 4), Prefs.used(p, day, 6));
    }

    final Map<String, Bytes> rows = new HashMap<>();
    private final Map<String, Bytes> shared = new HashMap<>();
    final Bytes total;

    // Days are stored as ISO dates. Old 1.0 totals have no per-app history.
    Traffic(SharedPreferences p, LocalDate end, int days) {
        Bytes sum = Bytes.ZERO, attributed = Bytes.ZERO;
        for (int i = 0; i < days; i++) sum = sum.plus(total(p, end.minusDays(i)));
        total = sum;
        String first = end.minusDays(days - 1L).toString(), last = end.toString();
        for (Map.Entry<String, ?> entry : p.getAll().entrySet()) {
            String key = entry.getKey();
            if (!key.startsWith("/app/",10) || !(entry.getValue() instanceof Long n)) continue;
            String date = key.substring(0,10);
            if (date.compareTo(first)<0 || date.compareTo(last)>0) continue;
            String app = key.substring(15, key.length()-2);
            Bytes value = key.endsWith("/4") ? new Bytes(n,0) : new Bytes(0,n);
            rows.merge(app, value, Bytes::plus);
            if (app.contains("+")) {
                for (String member : app.split("[+]")) shared.merge(member, value, Bytes::plus);
            }
            attributed = attributed.plus(value);
        }
        Bytes legacy = new Bytes(sum.four - attributed.four, sum.six - attributed.six);
        if (legacy.total()>0) rows.put(LEGACY,legacy);
    }

    // Selector only. The statistics screen always counts each shared row once.
    boolean hasSharedUsage(String pkg) { return shared.containsKey(pkg); }

    Bytes forApp(String pkg) {
        Bytes b = rows.getOrDefault(pkg, Bytes.ZERO);
        return hasSharedUsage(pkg) ? b.plus(shared.get(pkg)) : b;
    }
}
