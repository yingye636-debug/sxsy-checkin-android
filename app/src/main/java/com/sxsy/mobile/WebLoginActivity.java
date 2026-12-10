package com.sxsy.mobile;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 内置浏览器登录：打开书苑官方登录页，用户自己在网页里完成登录（图形验证码、滑动验证等都由网页处理），
 * 登录成功后用 CookieManager 把该域下的 Cookie 整串取出，校验登录态后存入本地账号库。
 *
 * 安全约束：WebView 只允许停留在书苑官方域名（发布页解析出的域名 + 发布页本身）且只走 https，
 * 其他域名的跳转一律拦截，避免被带到无关站点。
 */
public class WebLoginActivity extends AppCompatActivity {

    private static final long POLL_INTERVAL = 2500L;

    private WebView web;
    private ProgressBar progress;
    private TextView tvUrl;
    private TextView btnAction;

    private String baseHost = "";
    private boolean started = false;
    private boolean saving = false;
    private boolean finished = false;
    private String lastAuthSeen = "";

    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    /** 定时检查是否已登录（只读本地 Cookie，不发网络请求） */
    private final Runnable poller = new Runnable() {
        @Override
        public void run() {
            if (finished || isFinishing()) return;
            tryDetectLogin();
            ui.postDelayed(this, POLL_INTERVAL);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AccountStore.init(this);
        Prefs.init(this);
        Logs.init(this);
        setContentView(R.layout.activity_web_login);

        ((TextView) findViewById(R.id.tvTitle)).setText("网页登录");
        btnAction = findViewById(R.id.btnAction);
        btnAction.setText("我已登录，保存");
        btnAction.setVisibility(View.VISIBLE);
        findViewById(R.id.btnBack).setOnClickListener(v -> goBack());
        btnAction.setOnClickListener(v -> harvest(false));

        tvUrl = findViewById(R.id.tvUrl);
        progress = findViewById(R.id.progress);
        web = findViewById(R.id.web);

        setupWebView();

        progress.setVisibility(View.VISIBLE);
        // 进入前清掉 WebView 里残留的登录态，保证是全新登录（否则加第二个账号会直接命中上一个）
        clearCookies(v -> startLoad());
        ui.postDelayed(this::startLoad, 500); // 兜底：某些机型回调不触发
    }

    private void startLoad() {
        if (started) return;
        started = true;
        pool.execute(() -> {
            String h = Site.resolveHost(false);
            ui.post(() -> {
                baseHost = h;
                tvUrl.setText("https://" + h + "/member.php?mod=logging&action=login");
                web.loadUrl("https://" + h + "/member.php?mod=logging&action=login");
            });
        });
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);          // Discuz 登录是 AJAX，必须开
        s.setDomStorageEnabled(true);          // 站点用 localStorage / sessionStorage
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }
        });

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                progress.setVisibility(View.GONE);
                if (url != null) tvUrl.setText(url);
                restartPolling();
            }

            /** 返回 false：站内跳转都留在 WebView 里，不丢给外部浏览器 */
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl() == null ? null : request.getUrl().toString();
                if (isAllowed(url)) return false;
                blockExternal(url);
                return true;
            }
        });
    }

    private void restartPolling() {
        ui.removeCallbacks(poller);
        ui.postDelayed(poller, 1200);
    }

    // ---------- 域名白名单 ----------

    private boolean isAllowed(String url) {
        return urlAllowed(url, baseHost);
    }

    /** 只放行 https + 官方域名；about/javascript/data 交给 WebView 自身处理 */
    static boolean urlAllowed(String url, String base) {
        if (url == null) return true;
        Uri u;
        try {
            u = Uri.parse(url);
        } catch (Exception e) {
            return false;
        }
        String scheme = u.getScheme();
        if (scheme == null) return true; // 相对地址，交给 WebView 自己处理
        scheme = scheme.toLowerCase(Locale.ROOT);
        if ("about".equals(scheme) || "javascript".equals(scheme) || "data".equals(scheme)) return true;
        if (!"https".equals(scheme)) return false; // 只走 https
        String h = u.getHost();
        if (h == null) return false;
        return hostAllowed(h.toLowerCase(Locale.ROOT), base);
    }

    private boolean hostAllowed(String h) {
        return hostAllowed(h, baseHost);
    }

    /** 白名单：当前站点域名及其子域、发布页域名及其子域 */
    static boolean hostAllowed(String h, String base) {
        if (h == null || h.isEmpty()) return false;
        if (base != null && !base.isEmpty()
                && (h.equals(base) || h.endsWith("." + base))) {
            return true;
        }
        String publish = null;
        try {
            publish = Uri.parse(Prefs.PUBLISH_URL).getHost();
        } catch (Exception ignored) {
        }
        return publish != null && (h.equals(publish) || h.endsWith("." + publish));
    }

    private void blockExternal(String url) {
        String shown = "";
        try {
            Uri u = Uri.parse(url);
            shown = u.getHost() != null ? u.getHost() : u.getScheme();
        } catch (Exception ignored) {
        }
        toast("已拦截外部链接" + (shown == null || shown.isEmpty() ? "" : "：" + shown)
                + "\n这里只允许访问书苑官方域名");
    }

    // ---------- Cookie 读取 ----------

    private String readCookie() {
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.flush(); // 刚登录完 Cookie 可能还在内存里，先写盘再读更稳
            String[] urls = new String[]{
                    web == null ? null : web.getUrl(),
                    "https://" + baseHost + "/",
                    "https://www." + baseHost + "/"
            };
            for (String u : urls) {
                if (u == null || u.isEmpty()) continue;
                String c = cm.getCookie(u);
                if (c != null && !c.trim().isEmpty()) return c;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 取出 Discuz 的登录态 Cookie（xxx_auth / auth），没有则返回 null */
    static String authValue(String cookie) {
        if (cookie == null) return null;
        for (String part : cookie.split(";")) {
            part = part.trim();
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String k = part.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            if (!k.equals("auth") && !k.endsWith("_auth")) continue;
            String v = part.substring(eq + 1).trim();
            if (!v.isEmpty() && !"deleted".equalsIgnoreCase(v)) return k + "=" + v;
        }
        return null;
    }

    // ---------- 自动检测 / 手动保存 ----------

    private void tryDetectLogin() {
        if (saving || finished) return;
        String auth = authValue(readCookie());
        if (auth == null || auth.equals(lastAuthSeen)) return;
        lastAuthSeen = auth; // 只在首次看到登录态时发一次校验请求
        harvest(true);
    }

    private void harvest(boolean auto) {
        if (saving || finished) return;
        String cookie = readCookie();
        if (cookie == null) {
            if (!auto) toast("还没拿到 Cookie，请先在页面里完成登录");
            return;
        }

        saving = true;
        btnAction.setEnabled(false);
        btnAction.setText("验证中…");
        if (!auto) toast("正在验证登录状态…");

        final String checkHost = hostOf(web == null ? null : web.getUrl(), baseHost);
        pool.execute(() -> {
            Site.Probe p = Site.probe(checkHost, cookie);
            if (!p.logged) {
                ui.post(() -> {
                    saving = false;
                    btnAction.setEnabled(true);
                    btnAction.setText("我已登录，保存");
                    toast(auto
                            ? "检测到登录信息，但登录态还没生效\n确认登录成功后再点右上角保存"
                            : "还处于未登录状态，请先在页面里登录成功");
                });
                return;
            }
            final Account account = saveAccount(p, cookie);
            Logs.write(Logs.LEVEL_OK, account.displayName(), "网页登录成功，已保存 Cookie");
            ui.post(() -> {
                finished = true;
                clearCookies(null); // 保存后清理，避免下次进来还停在这个账号
                Toast.makeText(this, "登录成功，已保存：" + account.displayName(),
                        Toast.LENGTH_SHORT).show();
                setResult(RESULT_OK);
                finish();
            });
        });
    }

    /** uid 相同视为同一个账号，直接更新 Cookie；否则新建 */
    private Account saveAccount(Site.Probe p, String cookie) {
        Account target = null;
        if (!p.uid.isEmpty()) {
            for (Account a : AccountStore.list()) {
                if (p.uid.equals(a.uid)) {
                    target = a;
                    break;
                }
            }
        }
        if (target == null) target = new Account();
        target.type = Account.TYPE_COOKIE;
        target.cookie = cookie;
        target.enabled = true;
        if (!p.uid.isEmpty()) target.uid = p.uid;
        if (!p.money.isEmpty()) target.money = p.money;
        if (target.name == null || target.name.trim().isEmpty()) {
            if (!p.username.isEmpty()) target.name = p.username;
            else if (!p.uid.isEmpty()) target.name = "账号 " + p.uid;
            else target.name = "书苑账号";
        }
        AccountStore.upsert(target);
        return target;
    }

    private static String hostOf(String url, String fallback) {
        try {
            if (url != null) {
                String h = Uri.parse(url).getHost();
                if (h != null && !h.isEmpty()) return h.toLowerCase(Locale.ROOT);
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private void clearCookies(ValueCallback<Boolean> done) {
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.removeAllCookies(done);
            cm.flush();
        } catch (Throwable ignored) {
            if (done != null) done.onReceiveValue(Boolean.FALSE);
        }
    }

    // ---------- 生命周期 ----------

    @Override
    protected void onResume() {
        super.onResume();
        restartPolling();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(poller);
    }

    @Override
    public void onBackPressed() {
        goBack();
    }

    private void goBack() {
        if (web != null && web.canGoBack()) web.goBack();
        else finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        finished = true;
        ui.removeCallbacks(poller);
        pool.shutdownNow();
        try {
            if (web != null) {
                web.stopLoading();
                web.destroy();
                web = null;
            }
        } catch (Throwable ignored) {
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }
}
