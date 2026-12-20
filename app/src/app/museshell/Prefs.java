package app.museshell;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;

public class Prefs {
    private static final String NAME = "muse_shell";

    private static volatile SharedPreferences cached;
    private static volatile String cachedDeviceId;

    public static SharedPreferences sp(Context c) {
        SharedPreferences s = cached;
        if (s == null) {
            s = c.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
            cached = s;
        }
        return s;
    }

    public static String baseUrl(Context c) {
        return sp(c).getString("base_url", "https://phone.example.com");
    }

    public static String token(Context c) {
        return sp(c).getString("token", "");
    }

    public static String deviceId(Context c) {
        String id = cachedDeviceId;
        if (id != null) return id;
        id = sp(c).getString("device_id", null);
        if (id == null) {
            id = UUID.randomUUID().toString().substring(0, 8);
            sp(c).edit().putString("device_id", id).apply();
        }
        cachedDeviceId = id;
        return id;
    }

    public static boolean killSwitch(Context c) {
        return sp(c).getBoolean("kill_switch", false);
    }

    public static void setKillSwitch(Context c, boolean on) {
        sp(c).edit().putBoolean("kill_switch", on).apply();
    }
}
