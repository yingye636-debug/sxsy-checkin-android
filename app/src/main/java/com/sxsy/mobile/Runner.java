package com.sxsy.mobile;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/** 签到执行器：串行处理账号，自动在 Cookie 失效时回退到账号密码登录 */
public class Runner {

    public static class Result {
        public boolean ok;
        /** 今日此前已经签过（按成功处理） */
        public boolean already;
        public String message = "";
        public String money = "";
        public String uid = "";

        static Result fail(String msg) {
            Result r = new Result();
            r.ok = false;
            r.message = cleanMessage(msg);
            return r;
        }
    }

    public interface Listener {
        void onAccountStart(Account account);

        void onAccountDone(Account account, Result result);
    }

    /** 执行全部启用账号，返回更新后的列表（已持久化） */
    public static List<Account> runAll(Context context, Listener listener) {
        List<Account> accounts = AccountStore.list();
        String host = Site.resolveHost(false);
        Logs.write(Logs.LEVEL_INFO, "系统", "开始签到，当前域名 " + host + "，账号 " + countEnabled(accounts) + " 个");
        int alreadyCount = 0;
        for (Account a : accounts) {
            if (!a.enabled) continue;
            if (listener != null) listener.onAccountStart(a);
            Result r = runOne(a, host);
            a.lastTime = Prefs.now();
            a.lastResult = r.ok ? "ok" : "fail";
            a.lastMessage = r.message;
            if (r.ok) {
                a.signDate = Prefs.today();
                if (!r.money.isEmpty()) a.money = r.money;
                if (!r.uid.isEmpty()) a.uid = r.uid;
            }
            if (r.already) alreadyCount++;
            Logs.write(r.ok ? Logs.LEVEL_OK : Logs.LEVEL_ERR, a.displayName(), r.message);
            AccountStore.saveAll(accounts);
            if (listener != null) listener.onAccountDone(a, r);
        }
        AccountStore.saveAll(accounts);
        String tail = alreadyCount > 0 ? "，其中 " + alreadyCount + " 个今日已签过" : "";
        Logs.write(Logs.LEVEL_INFO, "系统", "签到结束，成功 " + countSigned(accounts) + "/" + countEnabled(accounts) + tail);
        return accounts;
    }

    private static int countEnabled(List<Account> list) {
        int n = 0;
        for (Account a : list) if (a.enabled) n++;
        return n;
    }

    private static int countSigned(List<Account> list) {
        int n = 0;
        for (Account a : list) if (a.enabled && "ok".equals(a.lastResult) && Prefs.today().equals(a.signDate)) n++;
        return n;
    }

    /** 单账号签到 */
    public static Result runOne(Account a, String host) {
        Http http = new Http();
        if (!a.cookie.isEmpty()) http.setCookieHeader(a.cookie);

        boolean cookieOk = http.hasCookie() && Site.checkCookie(host, http);
        if (!cookieOk) {
            boolean canLogin = !a.email.isEmpty() && !a.password.isEmpty();
            if (!canLogin) {
                return Result.fail("Cookie 已失效，请重新获取 Cookie 或改用邮箱密码登录");
            }
            String ocr = (a.ocrUrl != null && !a.ocrUrl.trim().isEmpty()) ? a.ocrUrl.trim() : Prefs.ocrUrl();
            Site.LoginResult lr = Site.login(host, http, a.email, a.password, ocr);
            if (!lr.ok) return Result.fail(lr.message);
            a.cookie = http.cookieHeader();
            AccountStore.upsert(a);
            Logs.write(Logs.LEVEL_INFO, a.displayName(), lr.message + "，已更新 Cookie");
        }

        Site.SignResult sr = Site.sign(host, http);
        if (!sr.ok && sr.needLogin && !a.email.isEmpty() && !a.password.isEmpty()) {
            String ocr = (a.ocrUrl != null && !a.ocrUrl.trim().isEmpty()) ? a.ocrUrl.trim() : Prefs.ocrUrl();
            Site.LoginResult lr = Site.login(host, http, a.email, a.password, ocr);
            if (lr.ok) {
                a.cookie = http.cookieHeader();
                AccountStore.upsert(a);
                sr = Site.sign(host, http);
            }
        }
        if (!sr.ok) {
            if (!sr.raw.isEmpty()) {
                Logs.write(Logs.LEVEL_INFO, a.displayName(), "站点返回：" + sr.raw);
            }
            return Result.fail(sr.message);
        }

        Site.Info info = Site.userInfo(host, http);
        boolean promo = Site.promotion(host, info.uid);
        Logs.write(Logs.LEVEL_INFO, a.displayName(),
                promo ? "推广访问已完成" : "推广访问未成功（不影响签到结果）");

        Result r = new Result();
        r.ok = true;
        r.already = sr.already;
        r.money = info.money;
        r.uid = info.uid;
        String msg = sr.already ? "今日已签到" : cleanMessage(sr.message);
        if (!info.money.isEmpty()) msg = msg + " · 金钱 " + info.money;
        r.message = msg;
        return r;
    }

    /** 站点返回的提示常带 HTML，统一转成一行可读文本 */
    private static String cleanMessage(String raw) {
        String s = Site.plain(raw);
        if (s.isEmpty()) return "签到完成";
        s = s.replaceAll("\\s+", " ").trim();
        if (s.length() > 80) s = s.substring(0, 80) + "…";
        return s;
    }

    public static List<Account> enabledAccounts() {
        List<Account> out = new ArrayList<>();
        for (Account a : AccountStore.list()) if (a.enabled) out.add(a);
        return out;
    }
}
