package com.lynkco.e03probe;

import android.app.job.JobParameters;
import android.app.job.JobService;

/**
 * v9：JobScheduler persisted job 自启通道。
 * 任务持久化跨重启，开机后由系统 JobScheduler 拉起；触发后按需重新调度，
 * 供下一次开机继续生效。
 */
public class BootJobService extends JobService {
    @Override
    public boolean onStartJob(JobParameters params) {
        BootTrigger.onTrigger(this, "job_scheduler");
        try {
            int boot = BootLog.bootCount(this);
            int last = OverlayPrefs.getInt(this, "trigger_job_last_boot", -1);
            if (last != boot) {
                OverlayPrefs.setInt(this, "trigger_job_last_boot", boot);
                BootTrigger.scheduleJob(this);
            }
        } catch (Throwable ignored) {
        }
        jobFinished(params, false);
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
