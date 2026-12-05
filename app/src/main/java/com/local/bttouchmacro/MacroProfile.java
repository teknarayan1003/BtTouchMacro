package com.local.bttouchmacro;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class MacroProfile {
    public String id;
    public String name;
    public int targetLoops;
    public int completedLoops;
    public long loopGapMs;
    public long cooldownHours;
    public long nextResetAtMs;
    public List<MacroStep> steps = new ArrayList<>();

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("name", name);
            o.put("targetLoops", targetLoops);
            o.put("completedLoops", completedLoops);
            o.put("loopGapMs", loopGapMs);
            o.put("cooldownHours", cooldownHours);
            o.put("nextResetAtMs", nextResetAtMs);
            JSONArray arr = new JSONArray();
            for (MacroStep s : steps) arr.put(s.toJson());
            o.put("steps", arr);
        } catch (Exception ignored) {}
        return o;
    }

    public static MacroProfile fromJson(JSONObject o) {
        MacroProfile p = new MacroProfile();
        p.id = o.optString("id", "prof_" + System.currentTimeMillis());
        p.name = o.optString("name", "Profile");
        p.targetLoops = Math.max(1, o.optInt("targetLoops", 20));
        p.completedLoops = Math.max(0, o.optInt("completedLoops", 0));
        p.loopGapMs = Math.max(400L, o.optLong("loopGapMs", 1800L));
        p.cooldownHours = Math.max(1L, o.optLong("cooldownHours", 24L));
        p.nextResetAtMs = o.optLong("nextResetAtMs", 0L);
        p.steps = new ArrayList<>();
        JSONArray arr = o.optJSONArray("steps");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject so = arr.optJSONObject(i);
                if (so != null) p.steps.add(MacroStep.fromJson(so));
            }
        }
        return p;
    }

    public int alarmCode() {
        return Math.abs(id.hashCode()) % 80000 + 3500;
    }
}
