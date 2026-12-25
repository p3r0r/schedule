package com.defu3.raspisanie;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import com.defu3.raspisanie.core.DateParser;

import java.time.LocalDate;

// Уведомления и фоновая проверка. JobScheduler позволяет минимум 15 минут —
// для проверки новых дат этого хватает, а батарею не сажает.

public final class Notifier {
    static final String CHANNEL = "raspisanie_updates";
    private static final int JOB = 7401;
    private static final int NOTIFY_ID = 7402;

    private Notifier() { }

    public static void channel(Context context) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel(
                CHANNEL, "Новое расписание", NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("Сообщение, когда появляется расписание на новую дату");
        ch.enableLights(true);
        ch.setLightColor(0xFF7CFFB2);
        nm.createNotificationChannel(ch);
    }

    public static void post(Context context, String title, String text, LocalDate date) {
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return; // разрешения нет — молча выходим
        }

        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (date != null) intent.putExtra("date", date.toString());
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pending = PendingIntent.getActivity(context, 0, intent, flags);

        Notification.Builder builder = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF7CFFB2)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pending)
                .setAutoCancel(true);
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.notify(NOTIFY_ID, builder.build());
    }

    public static void schedule(Context context, boolean on) {
        try {
            JobScheduler js = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;
            if (!on) {
                js.cancel(JOB);
                return;
            }
            JobInfo info = new JobInfo.Builder(JOB, new ComponentName(context, ScheduleJobService.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(15 * 60 * 1000L)
                    .setPersisted(true)
                    .build();
            js.schedule(info);
        } catch (Exception ignored) {
            // фоновая задача не должна ронять приложение
        }
    }

    public static void test(Context context) {
        post(context, "Уведомления работают",
                "Когда появится новое расписание, придёт такое же сообщение.",
                DateParser.today());
    }
}
