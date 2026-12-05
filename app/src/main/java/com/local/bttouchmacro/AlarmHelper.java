package com.local.bttouchmacro;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.List;

public final class AlarmHelper {
    public static final String EXTRA_ID = "prof_id";
    public static final String EXTRA_NAME = "prof_name";

    private AlarmHelper() {}

    public static void schedule(Context ctx, MacroProfile prof) {
        if (prof == null || prof.nextResetAtMs <= System.currentTimeMillis()) return;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent i = new Intent(ctx, ResetAlarmReceiver.class);
        i.putExtra(EXTRA_ID, prof.id);
        i.putExtra(EXTRA_NAME, prof.name);

        PendingIntent pi = PendingIntent.getBroadcast(
                ctx, prof.alarmCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent open = new Intent(ctx, MainActivity.class);
        PendingIntent showPi = PendingIntent.getActivity(
                ctx, prof.alarmCode() + 45000, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, prof.nextResetAtMs, pi);
            } else {
                AlarmManager.AlarmClockInfo info = new AlarmManager.AlarmClockInfo(prof.nextResetAtMs, showPi);
                am.setAlarmClock(info, pi);
            }
        } catch (SecurityException se) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, prof.nextResetAtMs, pi);
        }
    }

    public static void cancel(Context ctx, MacroProfile prof) {
        if (prof == null) return;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(ctx, ResetAlarmReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(
                ctx, prof.alarmCode(), i,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pi != null) {
            am.cancel(pi);
            pi.cancel();
        }
    }

    public static void rescheduleAll(Context ctx) {
        List<MacroProfile> all = MacroStore.loadAll(ctx);
        long now = System.currentTimeMillis();
        for (MacroProfile p : all) {
            if (p.nextResetAtMs > now) schedule(ctx, p);
        }
    }
}
