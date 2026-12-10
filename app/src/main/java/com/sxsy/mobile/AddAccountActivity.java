package com.sxsy.mobile;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AddAccountActivity extends AppCompatActivity {

    private static final int REQ_WEB_LOGIN = 101;

    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private Account editing;
    private String type = Account.TYPE_COOKIE;

    private TextView segCookie, segPassword;
    private LinearLayout boxCookie, boxPassword;
    private EditText etName, etCookie, etEmail, etPassword, etOcr;
    private MaterialButton btnSave;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AccountStore.init(this);
        Prefs.init(this);
        Logs.init(this);
        setContentView(R.layout.activity_add_account);

        ((TextView) findViewById(R.id.tvTitle)).setText("添加账号");
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        segCookie = findViewById(R.id.segCookie);
        segPassword = findViewById(R.id.segPassword);
        boxCookie = findViewById(R.id.boxCookie);
        boxPassword = findViewById(R.id.boxPassword);
        etName = findViewById(R.id.etName);
        etCookie = findViewById(R.id.etCookie);
        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);
        etOcr = findViewById(R.id.etOcr);
        btnSave = findViewById(R.id.btnSave);

        segCookie.setOnClickListener(v -> setType(Account.TYPE_COOKIE));
        segPassword.setOnClickListener(v -> setType(Account.TYPE_PASSWORD));
        findViewById(R.id.btnWebLogin).setOnClickListener(v ->
                startActivityForResult(new Intent(this, WebLoginActivity.class), REQ_WEB_LOGIN));

        String id = getIntent().getStringExtra("id");
        if (id != null) {
            editing = AccountStore.find(id);
            if (editing != null) {
                ((TextView) findViewById(R.id.tvTitle)).setText("编辑账号");
                etName.setText(editing.name);
                etCookie.setText(editing.cookie);
                etEmail.setText(editing.email);
                etPassword.setText(editing.password);
                etOcr.setText(editing.ocrUrl);
                setType(editing.type);
                btnSave.setText("保存并立即签到");
            }
        }
        if (editing == null) setType(Account.TYPE_COOKIE);

        btnSave.setOnClickListener(v -> save());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        pool.shutdownNow();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_WEB_LOGIN && resultCode == RESULT_OK) {
            // 账号已由网页登录保存，直接回首页
            setResult(RESULT_OK);
            finish();
        }
    }

    private void setType(String t) {
        type = t;
        boolean cookie = Account.TYPE_COOKIE.equals(t);
        boxCookie.setVisibility(cookie ? View.VISIBLE : View.GONE);
        boxPassword.setVisibility(cookie ? View.GONE : View.VISIBLE);

        segCookie.setBackgroundResource(cookie ? R.drawable.bg_btn_white : R.drawable.bg_card_soft);
        segCookie.setTextColor(ContextCompat.getColor(this, cookie ? R.color.brand : R.color.ink_2));
        segPassword.setBackgroundResource(cookie ? R.drawable.bg_card_soft : R.drawable.bg_btn_white);
        segPassword.setTextColor(ContextCompat.getColor(this, cookie ? R.color.ink_2 : R.color.brand));
    }

    private void save() {
        String cookie = text(etCookie);
        String email = text(etEmail);
        String password = text(etPassword);

        if (Account.TYPE_COOKIE.equals(type)) {
            if (cookie.isEmpty()) {
                toast("请粘贴账号 Cookie");
                return;
            }
        } else {
            if (email.isEmpty() || password.isEmpty()) {
                toast("请填写邮箱与密码");
                return;
            }
        }

        Account a = editing != null ? editing : new Account();
        a.type = type;
        a.name = text(etName);
        a.cookie = cookie;
        a.email = email;
        a.password = password;
        a.ocrUrl = text(etOcr);
        if (editing == null) a.enabled = true;
        AccountStore.upsert(a);

        btnSave.setEnabled(false);
        btnSave.setText("保存成功，正在签到…");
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
                toast(name + "：" + r.message);
                setResult(RESULT_OK);
                finish();
            });
        });
    }

    private String text(EditText et) {
        return et.getText() == null ? "" : et.getText().toString().trim();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
