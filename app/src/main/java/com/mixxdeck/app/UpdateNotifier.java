package com.mixxdeck.app;
import android.app.*;
import android.content.*;
import android.os.Build;
public class UpdateNotifier {
    static void notifyUpdate(Context ctx, String version, String notes) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("updates", "MixxDeck updates",
                    NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Notifies when a new MixxDeck version is available");
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(ctx, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 7, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(ctx, "updates") : new Notification.Builder(ctx);
        b.setSmallIcon(android.R.drawable.stat_sys_download_done)
         .setContentTitle("MixxDeck " + version + " is available")
         .setContentText(notes == null || notes.isEmpty() ? "Tap to open MixxDeck and update." : notes)
         .setStyle(new Notification.BigTextStyle().bigText(
             notes == null || notes.isEmpty() ? "Tap to open MixxDeck and update." : notes))
         .setContentIntent(pi).setAutoCancel(true);
        try { nm.notify(1001, b.build()); } catch (Exception ignored) {}
    }
    static void schedule(Context ctx) {
        try {
            android.app.job.JobScheduler js = (android.app.job.JobScheduler)
                    ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            android.app.job.JobInfo job = new android.app.job.JobInfo.Builder(1002,
                    new ComponentName(ctx, UpdateCheckService.class))
                    .setPeriodic(24L * 60 * 60 * 1000)
                    .setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build();
            js.schedule(job);
        } catch (Exception ignored) {}
    }
}
