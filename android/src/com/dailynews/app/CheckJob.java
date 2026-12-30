package com.dailynews.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import org.json.JSONObject;

/** 약 30분마다 새 회차가 있는지 확인하고, 있으면 받아 둔 뒤 알림을 띄운다. */
public class CheckJob extends JobService {
    private static final int ID = 1;

    static void schedule(Context c) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (s.getPendingJob(ID) != null) return;
        s.schedule(new JobInfo.Builder(ID, new ComponentName(c, CheckJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(30 * 60 * 1000L).setPersisted(true).build());
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("app", MODE_PRIVATE); }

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

    @Override public boolean onStartJob(final JobParameters p) {
        new Thread() { @Override public void run() {
            try { Store.sync(CheckJob.this); notifyNew(CheckJob.this); }
            finally { jobFinished(p, false); }
        } }.start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return false; }
}
