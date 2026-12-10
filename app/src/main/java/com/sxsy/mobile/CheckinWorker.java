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
        String title = ok == enabled ? "自动签到完成" : "自动签到 " + ok + "/" + enabled;
        String text;
        if (ok != enabled) {
            text = "成功 " + ok + " 个，失败：" + failed;
        } else if (already[0] > 0) {
            text = "全部 " + enabled + " 个账号今日已签到（其中 " + already[0] + " 个此前已签）";
        } else {
            text = "全部 " + enabled + " 个账号签到成功";
        }
        Notifier.notifyResult(ctx, title, text);
        Prefs.setLastCatchUpDate(Prefs.today());
        return Result.success();
    }
}
