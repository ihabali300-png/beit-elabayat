package com.ihab.beitabayat;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import java.util.Calendar;
import org.json.JSONArray;
import org.json.JSONObject;

/** تنبيه يومي بقايمة التحصيل: الزبونات اللي عدّى عليهم شهر من غير دفعة (القايمة بتتحدث كل ما التطبيق يتفتح). */
public class LateReceiver extends BroadcastReceiver {
    static final String CH = "collect";

    /** بيحفظ القايمة ويظبط التنبيه كل يوم الساعة 11 الصبح */
    static void schedule(Context ctx, String json) {
        ctx.getSharedPreferences("late", Context.MODE_PRIVATE).edit().putString("list", json).apply();
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 11); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis()) c.add(Calendar.DAY_OF_MONTH, 1);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 7, new Intent(ctx, LateReceiver.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (am != null) am.setInexactRepeating(AlarmManager.RTC_WAKEUP, c.getTimeInMillis(), AlarmManager.INTERVAL_DAY, pi);
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            schedule(ctx, ctx.getSharedPreferences("late", Context.MODE_PRIVATE).getString("list", "[]"));
            return;
        }
        try {
            SharedPreferences p = ctx.getSharedPreferences("late", Context.MODE_PRIVATE);
            JSONArray a = new JSONArray(p.getString("list", "[]"));
            if (a.length() == 0) return;
            StringBuilder names = new StringBuilder();
            long total = 0;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                total += o.optLong("due", 0);
                if (i < 6) { if (names.length() > 0) names.append("، "); names.append(o.optString("n")); }
            }
            if (a.length() > 6) names.append(" و").append(a.length() - 6).append(" كمان");
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CH, "قايمة التحصيل", NotificationManager.IMPORTANCE_DEFAULT));
            Intent open = new Intent(ctx, MainActivity.class).putExtra("open", "collect").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(ctx, 8, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(ctx, CH) : new Notification.Builder(ctx);
            b.setSmallIcon(android.R.drawable.ic_popup_reminder)
             .setContentTitle("⏰ " + a.length() + " زبونة عدّى عليها شهر من غير دفعة")
             .setContentText("الإجمالي " + total + " ج.م — " + names)
             .setStyle(new Notification.BigTextStyle().bigText("💳 الإجمالي " + total + " ج.م\n" + names))
             .setContentIntent(pi).setAutoCancel(true);
            nm.notify(77, b.build());
        } catch (Exception e) { }
    }
}
