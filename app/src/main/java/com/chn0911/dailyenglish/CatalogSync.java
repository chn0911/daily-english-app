package com.chn0911.dailyenglish;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class CatalogSync extends JobService {
    private static final int JOB_ID = 904;
    private Future<?> work;

    static void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(JOB_ID) != null) return;
        scheduler.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(context, CatalogSync.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(TimeUnit.HOURS.toMillis(6))
                .setPersisted(true)
                .build());
    }

    @Override public boolean onStartJob(JobParameters params) {
        work = GitHubRepository.SYNC.submit(() -> {
            boolean retry = false;
            try {
                new GitHubRepository(this).refresh(false);
            } catch (Exception unavailable) {
                retry = true;
            }
            if (!Thread.currentThread().isInterrupted()) jobFinished(params, retry);
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (work != null) work.cancel(true);
        return true;
    }
}
