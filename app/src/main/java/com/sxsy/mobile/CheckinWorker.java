package com.sxsy.mobile;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.List;

/** 后台自动签到任务 */
public class CheckinWorker extends Worker {

    public CheckinWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context ctx = getApplicationContext();
        AccountStore.init(ctx);
        Prefs.init(ctx);
        Logs.init(ctx);

        List<Account> accounts = Runner.enabledAccounts();
        if (accounts.isEmpty()) {
            Logs.write(Logs.LEVEL_INFO, "自动任务", "没有启用的账号，跳过");
            return Result.success();
        }

        final int[] already = {0};
        List<Account> updated = Runner.runAll(ctx, new Runner.Listener() {
            @Override
            public void onAccountStart(Account account) {
            }

            @Override
            public void onAccountDone(Account account, Runner.Result result) {
                if (result.already) already[0]++;
            }
        });
        int ok = 0, enabled = 0;
        StringBuilder failed = new StringBuilder();
        for (Account a : updated) {
            if (!a.enabled) continue;
            enabled++;
            if ("ok".equals(a.lastResult) && Prefs.today().equals(a.signDate)) {
                ok++;
            } else {
                if (failed.length() > 0) failed.append("、");
                failed.append(a.displayName());
            }
        }
        int fresh = ok - already[0];
        int failCount = enabled - ok;
        String text = "签到完成：成功 " + fresh + " · 已签 " + already[0] + " · 失败 " + failCount;
        if (failCount > 0) text = text + "（失败：" + failed + "）";
        String title = failCount == 0 ? "自动签到完成" : "自动签到 " + ok + "/" + enabled;
        Notifier.notifyResult(ctx, title, text);
        // 全部失败时清除当日标记，允许下次打开应用时自动重试
        if (enabled > 0 && ok == 0) {
            Prefs.setLastCatchUpDate("");
        } else {
            Prefs.setLastCatchUpDate(Prefs.today());
        }
        return Result.success();
    }
}
