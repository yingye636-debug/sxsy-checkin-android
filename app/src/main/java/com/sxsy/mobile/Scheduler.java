package com.sxsy.mobile;

import android.content.Context;

import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.util.Calendar;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** 自动签到调度：每个时间点一个每 24 小时的周期任务 */
public class Scheduler {

    public static final String TAG = "sxsy_auto";
    public static final String UNIQUE_PREFIX = "sxsy_daily_";

    public static void reschedule(Context context) {
        WorkManager wm = WorkManager.getInstance(context);
        wm.cancelAllWorkByTag(TAG);
        if (!Prefs.autoEnabled()) return;

        List<String> times = Prefs.times();
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        for (int i = 0; i < times.size(); i++) {
            long delay = delayUntil(times.get(i));
            PeriodicWorkRequest req = new PeriodicWorkRequest.Builder(
                    CheckinWorker.class, 24, TimeUnit.HOURS)
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .setConstraints(constraints)
                    .addTag(TAG)
                    .build();
            wm.enqueueUniquePeriodicWork(UNIQUE_PREFIX + i,
                    ExistingPeriodicWorkPolicy.REPLACE, req);
        }
    }

    /** 今天是否已经过了该时刻 */
    public static boolean passedToday(String hhmm) {
        int h = 9, m = 10;
        try {
            String[] parts = hhmm.split(":");
            h = Integer.parseInt(parts[0]);
            m = Integer.parseInt(parts[1]);
        } catch (Exception ignored) {
        }
        Calendar now = Calendar.getInstance();
        int nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return nowMinutes >= h * 60 + m;
    }

    /** 距离下一个 HH:mm 的毫秒数；已过该时刻则排到明天 */
    public static long delayUntil(String hhmm) {        int h = 9, m = 10;
        try {
            String[] parts = hhmm.split(":");
            h = Integer.parseInt(parts[0]);
            m = Integer.parseInt(parts[1]);
        } catch (Exception ignored) {
        }
        Calendar now = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.set(Calendar.HOUR_OF_DAY, h);
        target.set(Calendar.MINUTE, m);
        target.set(Calendar.SECOND, 0);
        target.set(Calendar.MILLISECOND, 0);
        if (target.getTimeInMillis() <= now.getTimeInMillis()) {
            target.add(Calendar.DAY_OF_YEAR, 1);
        }
        return target.getTimeInMillis() - now.getTimeInMillis();
    }
}
