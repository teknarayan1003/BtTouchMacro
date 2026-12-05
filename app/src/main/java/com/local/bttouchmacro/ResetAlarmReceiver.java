package com.local.bttouchmacro;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.RingtoneManager;
import android.os.Build;

import java.util.List;

public class ResetAlarmReceiver extends BroadcastReceiver {
    private static final String CHANNEL_ID = "bttouchmacro_reset_ch";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String id = intent.getStringExtra(AlarmHelper.EXTRA_ID);
        String name = intent.getStringExtra(AlarmHelper.EXTRA_NAME);
        if (name == null || name.isEmpty()) name = "BT Touch Task";

        List<MacroProfile> all = MacroStore.loadAll(context);
        boolean changed = false;
        for (MacroProfile p : all) {
            if (p.id.equals(id)) {
                p.completedLoops = 0;
                p.nextResetAtMs = 0L;
                changed = true;
                break;
            }
        }
        if (changed) MacroStore.saveAll(context, all);

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "24h Cooldown Alerts", NotificationManager.IMPORTANCE_HIGH);
            ch.enableVibration(true);
            nm.createNotificationChannel(ch);
        }

        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                context,
                id != null ? Math.abs(id.hashCode()) % 70000 : 101,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? new Notification.Builder(context, CHANNEL_ID)
                : new Notification.Builder(context);

        b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Window Unlocked: " + name)
                .setContentText("Cooldown finished. Tap to connect and run your loop.")
                .setAutoCancel(true)
                .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
                .setContentIntent(pi);

        try {
            int nid = id != null ? Math.abs(id.hashCode()) % 60000 + 450 : 451;
            nm.notify(nid, b.build());
        } catch (SecurityException ignored) {}
    }
}
