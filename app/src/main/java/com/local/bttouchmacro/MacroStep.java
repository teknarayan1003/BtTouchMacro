package com.local.bttouchmacro;

import org.json.JSONObject;

public class MacroStep {
    public static final String ACT_TAP = "TAP";
    public static final String ACT_TYPE = "TYPE";
    public static final String ACT_BACK = "BACK";
    public static final String ACT_SWIPE_UP = "SWIPE_UP";
    public static final String ACT_WAIT = "WAIT";

    public String label;
    public String action;
    public int xAbs;            // Absolute X: 0..10000 (0.00% to 100.00% of screen width)
    public int yAbs;            // Absolute Y: 0..10000 (0.00% to 100.00% of screen height)
    public String textPayload;  // For ACT_TYPE (e.g. "10" or "11,12,13")
    public boolean varyAmount;  // If true on ACT_TYPE, adds +(loopIdx % 5) to numeric amount
    public long delayAfterMs;
    public boolean pauseForPin;

    public MacroStep(String label, String action, int xAbs, int yAbs,
                     String textPayload, boolean varyAmount, long delayAfterMs, boolean pauseForPin) {
        this.label = label;
        this.action = action;
        this.xAbs = Math.max(0, Math.min(10000, xAbs));
        this.yAbs = Math.max(0, Math.min(10000, yAbs));
        this.textPayload = textPayload != null ? textPayload : "";
        this.varyAmount = varyAmount;
        this.delayAfterMs = Math.max(150L, delayAfterMs);
        this.pauseForPin = pauseForPin;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("label", label);
            o.put("action", action);
            o.put("xAbs", xAbs);
            o.put("yAbs", yAbs);
            o.put("textPayload", textPayload);
            o.put("varyAmount", varyAmount);
            o.put("delayAfterMs", delayAfterMs);
            o.put("pauseForPin", pauseForPin);
        } catch (Exception ignored) {}
        return o;
    }

    public static MacroStep fromJson(JSONObject o) {
        return new MacroStep(
                o.optString("label", "Step"),
                o.optString("action", ACT_TAP),
                o.optInt("xAbs", 5000),
                o.optInt("yAbs", 5000),
                o.optString("textPayload", ""),
                o.optBoolean("varyAmount", false),
                o.optLong("delayAfterMs", 1500L),
                o.optBoolean("pauseForPin", false)
        );
    }

    public String resolveTextForLoop(int loopIndex) {
        String raw = textPayload == null ? "" : textPayload.trim();
        if (raw.isEmpty()) return "";
        if (raw.contains(",")) {
            String[] parts = raw.split(",");
            if (parts.length > 0) {
                String pick = parts[loopIndex % parts.length].trim();
                if (!pick.isEmpty()) return pick;
            }
        }
        if (varyAmount) {
            try {
                int base = Integer.parseInt(raw);
                return String.valueOf(base + (loopIndex % 5));
            } catch (Exception ignored) {}
        }
        return raw;
    }

    public String describe() {
        String base;
        if (ACT_BACK.equals(action)) {
            base = "Android Back Key";
        } else if (ACT_TYPE.equals(action)) {
            base = "Type \"" + textPayload + "\"" + (varyAmount ? " (+0..4)" : "");
        } else if (ACT_SWIPE_UP.equals(action)) {
            base = "Swipe Up (Scroll)";
        } else if (ACT_WAIT.equals(action)) {
            base = "Wait Only";
        } else {
            base = String.format(java.util.Locale.US, "Tap (%.1f%%, %.1f%%)", xAbs / 100.0, yAbs / 100.0);
        }
        String w = String.format(java.util.Locale.US, "%.1fs", delayAfterMs / 1000.0);
        return label + " — " + base + " • wait " + w + (pauseForPin ? " • [PIN PAUSE]" : "");
    }
}
