package com.ahmed.zenallinone;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Automatic rate refresh. Does nothing unless live rates are turned on. */
public final class CurrencyAuto extends JobService {
    private static final int JOB_ID = 0x0C0FFEE;

    /** Matches the periodic job to the opt-in. Safe to call repeatedly. */
    static void schedule(Context c) {
        JobScheduler jobs = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (jobs == null) return;
        if (!CurrencyRepo.online(new Store(c))) {
            jobs.cancel(JOB_ID);
            return;
        }
        // Rescheduling would restart the 5-hour period.
        if (jobs.getPendingJob(JOB_ID) != null) return;
        jobs.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(c, CurrencyAuto.class))
                .setPeriodic(CurrencyLogic.AUTO_REFRESH_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build());
    }

    /** Foreground check: first run, or the saved copy is 5 hours old. */
    static void refreshIfDue(Store store) {
        if (CurrencyRepo.online(store) && CurrencyLogic.needsAutoRefresh(
                CurrencyRepo.cached(store), System.currentTimeMillis())) {
            CurrencyRepo.refresh(store, null);
        }
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        Store store = new Store(this);
        if (!CurrencyRepo.online(store)) {
            schedule(this); // opted out, e.g. by a restored backup
            return false;
        }
        // False when throttled or backing off; the next period retries.
        return CurrencyRepo.refresh(store, () -> jobFinished(params, false));
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
