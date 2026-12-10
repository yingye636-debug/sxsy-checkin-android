package com.sxsy.mobile;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private SwipeRefreshLayout swipe;
    private LinearLayout listContainer;
    private View emptyView;
    private MaterialButton btnSignAll;
    private TextView tvSigned, tvTotal, tvHeroSub, tvToday, tvDomain;
    private LinearProgressIndicator progress;
    private BottomNavigationView bottomNav;

    private boolean running = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AccountStore.init(this);
        Prefs.init(this);
        Logs.init(this);
        setContentView(R.layout.activity_main);

        swipe = findViewById(R.id.swipe);
        listContainer = findViewById(R.id.listContainer);
        emptyView = findViewById(R.id.emptyView);
        btnSignAll = findViewById(R.id.btnSignAll);
        tvSigned = findViewById(R.id.tvSigned);
        tvTotal = findViewById(R.id.tvTotal);
        tvHeroSub = findViewById(R.id.tvHeroSub);
        tvToday = findViewById(R.id.tvToday);
        tvDomain = findViewById(R.id.tvDomain);
        progress = findViewById(R.id.progress);
        bottomNav = findViewById(R.id.bottomNav);

        swipe.setColorSchemeColors(ContextCompat.getColor(this, R.color.brand));
        swipe.setOnRefreshListener(() -> signAll(false));

        btnSignAll.setOnClickListener(v -> signAll(false));
        findViewById(R.id.tvAdd).setOnClickListener(v -> openAdd(null));
        findViewById(R.id.btnAddFirst).setOnClickListener(v -> openWebLogin());
        findViewById(R.id.btnAddOther).setOnClickListener(v -> openAdd(null));
        findViewById(R.id.btnLogs).setOnClickListener(v -> startActivity(new Intent(this, LogsActivity.class)));
        findViewById(R.id.btnSettings).setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));

        bottomNav.setSelectedItemId(R.id.nav_checkin);
        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_checkin) return true;
            if (id == R.id.nav_logs) {
                startActivity(new Intent(this, LogsActivity.class));
            } else if (id == R.id.nav_settings) {
                startActivity(new Intent(this, SettingsActivity.class));
            }
            bottomNav.post(() -> bottomNav.setSelectedItemId(R.id.nav_checkin));
            return false;
        });

        requestNotificationPermission();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (bottomNav != null) bottomNav.setSelectedItemId(R.id.nav_checkin);
        render();
        maybeCatchUp();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        pool.shutdownNow();
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
            }
        }
    }

    // ---------- 渲染 ----------

    private void render() {
        List<Account> accounts = AccountStore.list();
        int enabled = 0, signed = 0;
        for (Account a : accounts) {
            if (!a.enabled) continue;
            enabled++;
            if (a.signedToday()) signed++;
        }

        tvSigned.setText(String.valueOf(signed));
        tvTotal.setText("/" + enabled + " 已签到");
        int pct = enabled == 0 ? 0 : Math.round(signed * 100f / enabled);
        progress.setProgressCompat(pct, true);

        if (accounts.isEmpty()) {
            tvHeroSub.setText("添加账号后即可开始每日签到");
        } else if (signed >= enabled && enabled > 0) {
            tvHeroSub.setText("今日全部账号已签到完成");
        } else {
            tvHeroSub.setText("还有 " + (enabled - signed) + " 个账号待签到");
        }
        // 定时自动签到默认关闭，没开时在卡片上直接提示；首次打开补签不受它影响
        if (!accounts.isEmpty() && !Prefs.autoEnabled()) {
            tvHeroSub.append(" · 定时自动签到未开启");
        }

        tvDomain.setText(Prefs.host());
        tvToday.setText(todayLabel());

        listContainer.removeAllViews();
        if (accounts.isEmpty()) {
            emptyView.setVisibility(View.VISIBLE);
        } else {
            emptyView.setVisibility(View.GONE);
            LayoutInflater inflater = LayoutInflater.from(this);
            for (Account a : accounts) {
                View item = inflater.inflate(R.layout.item_account, listContainer, false);
                bind(item, a);
                listContainer.addView(item);
            }
        }
        btnSignAll.setEnabled(!running && enabled > 0);
        btnSignAll.setText(running ? "签到中…" : "一键签到");
    }

    private void bind(View item, Account a) {
        TextView tvAvatar = item.findViewById(R.id.tvAvatar);
        TextView tvName = item.findViewById(R.id.tvName);
        TextView tvType = item.findViewById(R.id.tvType);
        TextView tvMeta = item.findViewById(R.id.tvMeta);
        TextView tvStatus = item.findViewById(R.id.tvStatus);
        TextView tvMessage = item.findViewById(R.id.tvMessage);
        TextView tvLast = item.findViewById(R.id.tvLast);
        TextView btnSign = item.findViewById(R.id.btnSign);
        View dot = item.findViewById(R.id.dot);
        View statusBox = item.findViewById(R.id.statusBox);
        ImageView btnMore = item.findViewById(R.id.btnMore);

        tvAvatar.setText(a.initial());
        tvName.setText(a.displayName());
        tvType.setText(a.isCookieType() ? "Cookie" : "邮箱密码");
        tvType.setBackgroundResource(a.isCookieType() ? R.drawable.bg_chip_gray : R.drawable.bg_chip);
        tvType.setTextColor(ContextCompat.getColor(this, a.isCookieType() ? R.color.ink_2 : R.color.brand));

        if (!a.enabled) {
            tvAvatar.setBackgroundResource(R.drawable.bg_avatar);
            tvAvatar.setTextColor(ContextCompat.getColor(this, R.color.ink_3));
            statusBox.setBackgroundResource(R.drawable.bg_chip_gray);
            dot.setBackgroundResource(R.drawable.bg_dot);
            tvStatus.setText("已停用");
            tvStatus.setTextColor(ContextCompat.getColor(this, R.color.ink_3));
        } else if (a.signedToday()) {
            tvAvatar.setBackgroundResource(R.drawable.bg_avatar_ok);
            tvAvatar.setTextColor(ContextCompat.getColor(this, R.color.ok));
            statusBox.setBackgroundResource(R.drawable.bg_chip_ok);
            dot.setBackgroundResource(R.drawable.bg_dot_ok);
            tvStatus.setText("今日已签");
            tvStatus.setTextColor(ContextCompat.getColor(this, R.color.ok));
        } else if ("fail".equals(a.lastResult)) {
            tvAvatar.setBackgroundResource(R.drawable.bg_avatar_err);
            tvAvatar.setTextColor(ContextCompat.getColor(this, R.color.err));
            statusBox.setBackgroundResource(R.drawable.bg_chip_err);
            dot.setBackgroundResource(R.drawable.bg_dot_err);
            tvStatus.setText("失败");
            tvStatus.setTextColor(ContextCompat.getColor(this, R.color.err));
        } else {
            tvAvatar.setBackgroundResource(R.drawable.bg_avatar);
            tvAvatar.setTextColor(ContextCompat.getColor(this, R.color.brand));
            statusBox.setBackgroundResource(R.drawable.bg_chip_gray);
            dot.setBackgroundResource(R.drawable.bg_dot);
            tvStatus.setText("未签到");
            tvStatus.setTextColor(ContextCompat.getColor(this, R.color.ink_2));
        }

        StringBuilder meta = new StringBuilder();
        if (!a.money.isEmpty()) meta.append("金钱 ").append(a.money);
        if (!a.uid.isEmpty()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append("UID ").append(a.uid);
        }
        tvMeta.setText(meta.length() == 0 ? "尚未获取账号信息" : meta.toString());

        if (a.lastMessage != null && !a.lastMessage.isEmpty()) {
            tvMessage.setVisibility(View.VISIBLE);
            tvMessage.setText(a.lastMessage);
        } else {
            tvMessage.setVisibility(View.GONE);
        }

        tvLast.setText(a.lastTime.isEmpty() ? "尚未执行" : "上次执行 " + a.lastTime);
        btnSign.setAlpha(a.enabled && !running ? 1f : 0.4f);
        btnSign.setOnClickListener(v -> signOne(a.id));
        btnMore.setOnClickListener(v -> showSheet(a));
        item.setOnClickListener(v -> showSheet(a));
    }

    private String todayLabel() {
        Date now = new Date();
        String date = new SimpleDateFormat("M月d日", Locale.CHINA).format(now);
        String[] weeks = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
        Calendar c = Calendar.getInstance();
        return "TODAY · " + date + " " + weeks[c.get(Calendar.DAY_OF_WEEK) - 1];
    }

    // ---------- 签到 ----------

    private void signAll(boolean silent) {
        if (running) return;
        if (AccountStore.countEnabled() == 0) {
            if (!silent) toast("请先添加并启用账号");
            swipe.setRefreshing(false);
            return;
        }
        running = true;
        render();
        pool.execute(() -> {
            int ok = 0, total = 0;
            final int[] already = {0};
            StringBuilder failed = new StringBuilder();
            try {
                List<Account> updated = Runner.runAll(this, new Runner.Listener() {
                    @Override
                    public void onAccountStart(Account account) {
                        main.post(() -> tvHeroSub.setText("正在签到：" + account.displayName()));
                    }

                    @Override
                    public void onAccountDone(Account account, Runner.Result result) {
                        if (result.already) already[0]++;
                        main.post(MainActivity.this::render);
                    }
                });
                for (Account a : updated) {
                    if (!a.enabled) continue;
                    total++;
                    if (a.signedToday()) ok++;
                    else if (failed.length() > 0) failed.append("、");
                    else failed.append(a.displayName());
                }
                // 全部失败（如打开时断网）时清除当日标记，下次打开自动重试；
                // 有任一成功/已签则维持"今天已签"，避免同一天反复自动签到
                if (total > 0 && ok == 0) {
                    Prefs.setLastCatchUpDate("");
                } else {
                    Prefs.setLastCatchUpDate(Prefs.today());
                }
            } catch (Exception e) {
                Logs.write(Logs.LEVEL_ERR, "系统", "签到过程异常：" + Site.safe(e));
                Prefs.setLastCatchUpDate("");
            }
            int finalOk = ok, finalTotal = total, finalAlready = already[0];
            String failNames = failed.toString();
            main.post(() -> {
                running = false;
                swipe.setRefreshing(false);
                render();
                if (finalTotal == 0) return;
                int fresh = finalOk - finalAlready;
                int failCount = finalTotal - finalOk;
                String text = "签到完成：成功 " + fresh + " · 已签 " + finalAlready + " · 失败 " + failCount;
                toast(text);
                if (failCount == 0) {
                    Notifier.notifyResult(this, "签到完成", text);
                } else {
                    Notifier.notifyResult(this, "签到 " + finalOk + "/" + finalTotal,
                            text + "（失败：" + failNames + "）");
                }
            });
        });
    }

    private void signOne(String id) {
        if (running) {
            toast("正在签到中，请稍候");
            return;
        }
        Account a = AccountStore.find(id);
        if (a == null) return;
        if (!a.enabled) {
            toast("该账号已停用");
            return;
        }
        running = true;
        render();
        final String name = a.displayName();
        pool.execute(() -> {
            String host = Site.resolveHost(false);
            Runner.Result r = Runner.runOne(a, host);
            a.lastTime = Prefs.now();
            a.lastResult = r.ok ? "ok" : "fail";
            a.lastMessage = r.message;
            if (r.ok) {
                a.signDate = Prefs.today();
                if (!r.money.isEmpty()) a.money = r.money;
                if (!r.uid.isEmpty()) a.uid = r.uid;
            }
            AccountStore.upsert(a);
            Logs.write(r.ok ? Logs.LEVEL_OK : Logs.LEVEL_ERR, name, r.message);
            main.post(() -> {
                running = false;
                render();
                toast(name + "：" + r.message);
            });
        });
    }

    /**
     * 本次打开是否需要执行首次打开签到。
     * 只看三件事：补签开关是否打开、今天是否已经触发过、有没有启用中的账号。
     * 与「自动签到」定时开关、设定的时间点都无关。
     */
    static boolean shouldCatchUp(boolean catchUpEnabled, String lastDate, String today, int enabledAccounts) {
        return catchUpEnabled && enabledAccounts > 0 && !today.equals(lastDate);
    }

    /**
     * 每天首次打开应用时自动签到一次。
     * 当天已触发过则不再重复。若全部失败（如打开时断网），会清除当日标记，下次打开自动重试。
     */
    private void maybeCatchUp() {
        if (running) return;
        if (!shouldCatchUp(Prefs.catchUp(), Prefs.lastCatchUpDate(), Prefs.today(),
                AccountStore.countEnabled())) {
            return;
        }
        // 先标记今天已触发，防止 onResume 再次调用时重复签到
        Prefs.setLastCatchUpDate(Prefs.today());
        toast("首次打开自动签到中…");
        signAll(true);
    }

    // ---------- 账号操作 ----------

    private void openAdd(String id) {
        Intent i = new Intent(this, AddAccountActivity.class);
        if (id != null) i.putExtra("id", id);
        startActivity(i);
    }

    private void openWebLogin() {
        startActivity(new Intent(this, WebLoginActivity.class));
    }

    private void showSheet(Account a) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.sheet_account, null, false);
        dialog.setContentView(view);

        ((TextView) view.findViewById(R.id.tvTitle)).setText(a.displayName());
        StringBuilder sub = new StringBuilder(a.isCookieType() ? "Cookie 登录" : "邮箱密码登录");
        if (!a.money.isEmpty()) sub.append(" · 金钱 ").append(a.money);
        ((TextView) view.findViewById(R.id.tvSub)).setText(sub.toString());

        view.findViewById(R.id.optSign).setOnClickListener(v -> {
            dialog.dismiss();
            signOne(a.id);
        });
        view.findViewById(R.id.optEdit).setOnClickListener(v -> {
            dialog.dismiss();
            openAdd(a.id);
        });
        view.findViewById(R.id.optCopy).setOnClickListener(v -> {
            dialog.dismiss();
            if (a.cookie.isEmpty()) {
                toast("该账号暂无 Cookie");
                return;
            }
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("cookie", a.cookie));
                toast("Cookie 已复制");
            }
        });
        ((TextView) view.findViewById(R.id.optToggle)).setText(a.enabled ? "停用该账号" : "启用该账号");
        view.findViewById(R.id.optToggle).setOnClickListener(v -> {
            dialog.dismiss();
            a.enabled = !a.enabled;
            AccountStore.upsert(a);
            render();
            toast(a.enabled ? "已启用" : "已停用");
        });
        view.findViewById(R.id.optDelete).setOnClickListener(v -> {
            dialog.dismiss();
            new AlertDialog.Builder(this)
                    .setTitle("删除账号")
                    .setMessage("确定删除「" + a.displayName() + "」吗？本机保存的 Cookie 与密码将一并清除。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("删除", (d, w) -> {
                        AccountStore.delete(a.id);
                        render();
                        toast("已删除");
                    })
                    .show();
        });
        dialog.show();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }
}
