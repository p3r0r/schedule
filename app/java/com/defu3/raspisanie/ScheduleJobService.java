package com.defu3.raspisanie;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;

// Фоновая проверка новых дат. Android сам запускает её примерно раз в 15 минут.

public class ScheduleJobService extends JobService {
    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context context = getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                try {
                    PdfBox.init(context);
                    Store store = new Store(context);
                    if (store.notifyEnabled()) UpdateChecker.check(context, true);
                } finally {
                    jobFinished(params, false);
                }
            }
        }, "check-job").start();
        return true; // работа идёт в фоне, завершим в jobFinished
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
