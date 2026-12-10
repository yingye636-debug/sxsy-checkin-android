package com.sxsy.mobile;

import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import androidx.appcompat.widget.SwitchCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SettingsActivity extends AppCompatActivity {

    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private LinearLayout timeContainer;
    private EditText etOcr;
    private TextView tvDomainValue;

    private ActivityResultLauncher<Intent> createDoc;
    private ActivityResultLauncher<Intent> openDoc;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AccountStore.init(this);
        Prefs.init(this);
        Logs.init(this);
        setContentView(R.layout.activity_settings);

        ((TextView) findViewById(R.id.tvTitle)).setText("设置");
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        timeContainer = findViewById(R.id.timeContainer);
        etOcr = findViewById(R.id.etOcr);

        setupSwitch(findViewById(R.id.swAuto), "自动签到", "到点后由后台任务自动完成全部账号签到",
                Prefs.autoEnabled(), (b, checked) -> {
                    Prefs.setAutoEnabled(checked);
                    Scheduler.reschedule(this);
                    renderTimes();
                    toast(checked ? "已开启自动签到" : "已关闭自动签到");
                });

        setupSwitch(findViewById(R.id.swCatchUp), "每天首次打开补签", "每天第一次打开应用时自动签到一次，之后再次打开不会重复",
                Prefs.catchUp(), (b, checked) -> {
                    Prefs.setCatchUp(checked);
                    toast(checked ? "已开启首次打开自动签到" : "已关闭首次打开自动签到");
                });

        setupSwitch(findViewById(R.id.swNotify), "签到结果通知", "自动签到完成后推送结果提醒",
                Prefs.notifyEnabled(), (b, checked) -> Prefs.setNotify(checked));

        setupSwitch(findViewById(R.id.swAutoHost), "自动获取最新域名", "从发布页解析书苑当前域名，域名变更时无需手动修改",
                Prefs.autoHost(), (b, checked) -> {
                    Prefs.setAutoHost(checked);
                    if (checked) refreshHost();
                    else updateDomainValue();
                });

        View itemDomain = findViewById(R.id.itemDomain);
        tvDomainValue = itemDomain.findViewById(R.id.tvValue);
        setupItem(itemDomain, R.drawable.ic_refresh, "当前域名", "", v -> {
            if (Prefs.autoHost()) refreshHost();
            else manualHost();
        });

        setupItem(findViewById(R.id.itemExport), R.drawable.ic_download, "导出账号", "",
                v -> exportAccounts());
        setupItem(findViewById(R.id.itemImport), R.drawable.ic_upload, "导入账号", "",
                v -> importAccounts());
        setupItem(findViewById(R.id.itemClearLogs), R.drawable.ic_trash, "清空签到日志", "",
                v -> new AlertDialog.Builder(this)
                        .setTitle("清空日志")
                        .setMessage("将删除本机保存的全部签到日志，确定继续吗？")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("清空", (d, w) -> {
                            Logs.clear();
                            toast("日志已清空");
                        })
                        .show());

        setupItem(findViewById(R.id.itemHelp), R.drawable.ic_info, "使用说明", "",
                v -> openDoc("help", "使用说明"));
        setupItem(findViewById(R.id.itemPrivacy), R.drawable.ic_shield, "隐私协议", "",
                v -> openDoc("privacy", "隐私协议"));
        setupItem(findViewById(R.id.itemVersion), R.drawable.ic_book, "版本", versionName(), null);

        findViewById(R.id.btnAddTime).setOnClickListener(v -> addTime());

        etOcr.setText(Prefs.ocrUrl());
        etOcr.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                Prefs.setOcrUrl(etOcr.getText() == null ? "" : etOcr.getText().toString());
                toast("验证码识别地址已保存");
            }
        });

        createDoc = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
            Uri uri = result.getData().getData();
            if (uri == null) return;
            try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                if (os == null) {
                    toast("无法写入文件");
                    return;
                }
                os.write(exportJson().getBytes(StandardCharsets.UTF_8));
                toast("导出成功，文件含账号敏感信息，请妥善保管");
            } catch (Exception e) {
                toast("导出失败：" + Site.safe(e));
            }
        });

        openDoc = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
            Uri uri = result.getData().getData();
            if (uri == null) return;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) {
                    toast("无法读取文件");
                    return;
                }
                BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
                int n = importJson(sb.toString());
                toast("成功导入 " + n + " 个账号");
            } catch (Exception e) {
                toast("导入失败，文件格式不正确");
            }
        });

        renderTimes();
        updateDomainValue();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Prefs.setOcrUrl(etOcr.getText() == null ? "" : etOcr.getText().toString());
        pool.shutdownNow();
    }

    // ---------- 通用绑定 ----------

    private void setupSwitch(View root, String label, String desc, boolean checked,
                             CompoundButton.OnCheckedChangeListener listener) {
        ((TextView) root.findViewById(R.id.tvLabel)).setText(label);
        ((TextView) root.findViewById(R.id.tvDesc)).setText(desc);
        SwitchCompat sw = root.findViewById(R.id.switcher);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener(listener);
    }

    private void setupItem(View root, int icon, String label, String value, View.OnClickListener listener) {
        ((ImageView) root.findViewById(R.id.ivIcon)).setImageResource(icon);
        ((TextView) root.findViewById(R.id.tvLabel)).setText(label);
        TextView tvValue = root.findViewById(R.id.tvValue);
        if (value != null && !value.isEmpty()) {
            tvValue.setVisibility(View.VISIBLE);
            tvValue.setText(value);
        }
        if (listener == null) {
            root.findViewById(R.id.ivArrow).setVisibility(View.GONE);
            root.setClickable(false);
        } else {
            root.setOnClickListener(listener);
        }
    }

    private String versionName() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return "v" + pi.versionName;
        } catch (Exception e) {
            return "";
        }
    }

    // ---------- 时间点 ----------

    private void renderTimes() {
        timeContainer.removeAllViews();
        List<String> times = Prefs.times();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (final String t : times) {
            View row = inflater.inflate(R.layout.item_time, timeContainer, false);
            ((TextView) row.findViewById(R.id.tvTime)).setText(t);
            row.findViewById(R.id.btnDelete).setOnClickListener(v -> {
                List<String> list = new ArrayList<>(Prefs.times());
                if (list.size() <= 1) {
                    toast("至少保留一个时间点");
                    return;
                }
                list.remove(t);
                Prefs.setTimes(list);
                Scheduler.reschedule(this);
                renderTimes();
            });
            timeContainer.addView(row);
        }
        timeContainer.setAlpha(Prefs.autoEnabled() ? 1f : 0.45f);
        findViewById(R.id.btnAddTime).setAlpha(Prefs.autoEnabled() ? 1f : 0.45f);
    }

    private void addTime() {
        if (!Prefs.autoEnabled()) {
            toast("请先开启自动签到");
            return;
        }
        new TimePickerDialog(this, (view, hour, minute) -> {
            String t = String.format(Locale.CHINA, "%02d:%02d", hour, minute);
            List<String> list = new ArrayList<>(Prefs.times());
            if (list.contains(t)) {
                toast("该时间点已存在");
                return;
            }
            list.add(t);
            Collections.sort(list);
            Prefs.setTimes(list);
            Scheduler.reschedule(this);
            renderTimes();
        }, 9, 10, true).show();
    }

    // ---------- 域名 ----------

    private void updateDomainValue() {
        tvDomainValue.setVisibility(View.VISIBLE);
        tvDomainValue.setText(Prefs.host());
    }

    private void refreshHost() {
        toast("正在获取最新域名…");
        pool.execute(() -> {
            String host = Site.resolveHost(true);
            main.post(() -> {
                updateDomainValue();
                toast("当前域名：" + host);
            });
        });
    }

    private void manualHost() {
        final EditText input = new EditText(this);
        input.setText(Prefs.host());
        input.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("手动指定域名")
                .setMessage("请填写书苑当前域名，例如 sxsy21.com")
                .setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (d, w) -> {
                    String v = input.getText() == null ? "" : input.getText().toString().trim();
                    v = v.replace("https://", "").replace("http://", "").replaceAll("/.*$", "");
                    if (v.isEmpty()) {
                        toast("域名不能为空");
                        return;
                    }
                    Prefs.setHost(v);
                    updateDomainValue();
                    toast("已保存");
                })
                .show();
    }

    // ---------- 导入导出 ----------

    private String exportJson() {
        JSONArray arr = new JSONArray();
        for (Account a : AccountStore.list()) {
            try {
                arr.put(a.toJson());
            } catch (Exception ignored) {
            }
        }
        JSONObject root = new JSONObject();
        try {
            root.put("app", "sxsy-checkin");
            root.put("version", 1);
            root.put("export_time", Prefs.now());
            root.put("accounts", arr);
            return root.toString(2);
        } catch (Exception e) {
            return "{\"accounts\":" + arr + "}";
        }
    }

    private int importJson(String raw) throws Exception {
        JSONObject root = new JSONObject(raw);
        JSONArray arr = root.optJSONArray("accounts");
        if (arr == null) throw new IllegalArgumentException("缺少 accounts 字段");
        int n = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Account a = Account.fromJson(o);
            if (a.cookie.isEmpty() && a.email.isEmpty()) continue;
            AccountStore.upsert(a);
            n++;
        }
        return n;
    }

    private void exportAccounts() {
        if (AccountStore.list().isEmpty()) {
            toast("还没有账号可导出");
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "sxsy-accounts-" + Prefs.today() + ".json");
        createDoc.launch(i);
    }

    private void importAccounts() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain"});
        openDoc.launch(i);
    }

    private void openDoc(String name, String title) {
        Intent i = new Intent(this, DocsActivity.class);
        i.putExtra("doc", name);
        i.putExtra("title", title);
        startActivity(i);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
