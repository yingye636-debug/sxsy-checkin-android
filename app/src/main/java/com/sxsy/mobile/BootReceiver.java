package com.sxsy.mobile;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机 / 应用更新后恢复自动签到任务 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Prefs.autoEnabled()) {
            Scheduler.reschedule(context);
        }
    }
}
