package com.islamicai.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Phone par user ki settings save karna (personalization). */
public class Prefs {
    private static final String FILE = "islamic_ai_prefs";
    public static final String DEFAULT_SERVER = "http://10.0.2.2:8000";

    private final SharedPreferences sp;

    private Prefs(Context c) {
        sp = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static Prefs get(Context c) {
        return new Prefs(c);
    }

    /** Har phone ka ek alag (random) user id, pehli dafa ban jata hai. */
    public String getUserId() {
        String id = sp.getString("user_id", null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            sp.edit().putString("user_id", id).apply();
        }
        return id;
    }

    public boolean isSetupDone() { return sp.getBoolean("setup_done", false); }
    public String getName() { return sp.getString("name", ""); }
    public String getLanguage() { return sp.getString("language", "Urdu"); }
    public String getLevel() { return sp.getString("level", "beginner"); }
    public String getServerUrl() { return sp.getString("server", DEFAULT_SERVER); }

    public Set<String> getSources() {
        return new HashSet<>(sp.getStringSet("sources",
                new HashSet<>(Arrays.asList("quran", "hadith", "tafsir"))));
    }

    public void save(String name, String language, String level, String server, Set<String> sources) {
        sp.edit()
                .putString("name", name)
                .putString("language", language)
                .putString("level", level)
                .putString("server", normalizeUrl(server))
                .putStringSet("sources", new HashSet<>(sources))
                .putBoolean("setup_done", true)
                .apply();
    }

    public static String normalizeUrl(String url) {
        String u = url == null ? "" : url.trim();
        if (u.isEmpty()) return DEFAULT_SERVER;
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://" + u;
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    /** Backend ke POST /users ke liye JSON. */
    public JSONObject toUserJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", getUserId());
        o.put("name", getName());
        o.put("language", getLanguage());
        o.put("level", getLevel());
        o.put("sources", new JSONArray(getSources()));
        return o;
    }
}
