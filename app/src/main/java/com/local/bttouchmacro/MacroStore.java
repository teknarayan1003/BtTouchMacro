package com.local.bttouchmacro;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class MacroStore {
    private static final String PREFS = "bttouchmacro_v2_prefs";
    private static final String KEY_PROFILES = "profiles_json";
    private static final String KEY_ACTIVE_ID = "active_id";

    private MacroStore() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static List<MacroProfile> loadAll(Context ctx) {
        String raw = prefs(ctx).getString(KEY_PROFILES, null);
        List<MacroProfile> list = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) {
            list = defaults();
            saveAll(ctx, list);
            return list;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) list.add(MacroProfile.fromJson(o));
            }
        } catch (Exception ignored) {}
        return list;
    }

    public static void saveAll(Context ctx, List<MacroProfile> list) {
        JSONArray arr = new JSONArray();
        for (MacroProfile p : list) arr.put(p.toJson());
        prefs(ctx).edit().putString(KEY_PROFILES, arr.toString()).apply();
    }

    public static void saveSingle(Context ctx, MacroProfile updated) {
        List<MacroProfile> all = loadAll(ctx);
        boolean found = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(updated.id)) {
                all.set(i, updated);
                found = true;
                break;
            }
        }
        if (!found) all.add(updated);
        saveAll(ctx, all);
    }

    public static String getActiveId(Context ctx) {
        return prefs(ctx).getString(KEY_ACTIVE_ID, "");
    }

    public static void setActiveId(Context ctx, String id) {
        prefs(ctx).edit().putString(KEY_ACTIVE_ID, id).apply();
    }

    public static boolean applyExpiredResets(Context ctx, List<MacroProfile> list) {
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (MacroProfile p : list) {
            if (p.nextResetAtMs > 0 && now >= p.nextResetAtMs) {
                p.completedLoops = 0;
                p.nextResetAtMs = 0L;
                changed = true;
            }
        }
        if (changed) saveAll(ctx, list);
        return changed;
    }

    private static List<MacroProfile> defaults() {
        List<MacroProfile> list = new ArrayList<>();

        MacroProfile shriram = new MacroProfile();
        shriram.id = "prof_shriram";
        shriram.name = "Shriram One (20x)";
        shriram.targetLoops = 20;
        shriram.loopGapMs = 1800L;
        shriram.cooldownHours = 24L;
        list.add(shriram);

        MacroProfile timepay = new MacroProfile();
        timepay.id = "prof_timepay";
        timepay.name = "TimePay (10x)";
        timepay.targetLoops = 10;
        timepay.loopGapMs = 1800L;
        timepay.cooldownHours = 24L;
        list.add(timepay);

        MacroProfile bhim = new MacroProfile();
        bhim.id = "prof_bhim";
        bhim.name = "BHIM (10x)";
        bhim.targetLoops = 10;
        bhim.loopGapMs = 1800L;
        bhim.cooldownHours = 24L;
        list.add(bhim);

        return list;
    }
}
