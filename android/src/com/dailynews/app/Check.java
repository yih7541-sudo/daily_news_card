package com.dailynews.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobScheduler;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import org.json.JSONObject;

/** 정해진 시각에 딱 한 번 새 회차를 확인하고, 있으면 받아 둔 뒤 알림을 띄운다. */
public class Check extends BroadcastReceiver {
    private static final String ACTION = "com.dailynews.app.CHECK";
    private static final int ID = 1;

    /** 다음 확인 하나만 예약한다. 다시 불러도 같은 예약을 덮어쓸 뿐이다. */
    static void schedule(Context c) {
        c.getSystemService(JobScheduler.class).cancelAll(); // 1.1까지 쓰던 30분 간격 확인
        PendingIntent p = PendingIntent.getBroadcast(c, 0, new Intent(c, Check.class).setAction(ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager a = c.getSystemService(AlarmManager.class);
        long at = Schedule.next(System.currentTimeMillis());
        try { a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p); }
        catch (SecurityException e) { a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p); }
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("app", Context.MODE_PRIVATE); }

    static void channel(Context c) {
        c.getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("edition", "새 회차", NotificationManager.IMPORTANCE_DEFAULT));
    }

    /** 화면에서 이미 본 회차는 알리지 않는다. */
    static void markSeen(Context c) {
        JSONObject n = Store.newest(c);
        if (n != null) prefs(c).edit().putString("notified", n.optString("key")).apply();
    }

    static void notifyNew(Context c) {
        JSONObject n = Store.newest(c);
        if (n == null) return;
        String key = n.optString("key");
        if (key.compareTo(prefs(c).getString("notified", "")) <= 0) return;
        channel(c);
        Intent i = new Intent(c, MainActivity.class).putExtra("key", key)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent p = PendingIntent.getActivity(c, 0, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String text = n.optString("summary");
        c.getSystemService(NotificationManager.class).notify(ID, new Notification.Builder(c, "edition")
            .setSmallIcon(R.drawable.ic_note).setColor(0xFF1F4E8C)
            .setContentTitle(n.optString("label") + " " + n.optString("edition") + " 브리핑")
            .setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
            .setContentIntent(p).setAutoCancel(true).build());
        prefs(c).edit().putString("notified", key).apply();
    }

    @Override public void onReceive(Context context, Intent i) {
        final Context c = context.getApplicationContext();
        schedule(c); // 재부팅·앱 업데이트·시각 변경 때도 다시 예약
        if (!ACTION.equals(i.getAction())) return;
        final PendingResult r = goAsync();
        new Thread() { @Override public void run() {
            try { Store.sync(c); notifyNew(c); } finally { r.finish(); }
        } }.start();
    }
}
