package com.sxsy.mobile;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.UUID;

/** 一个站点账号：Cookie 方式或 邮箱密码 方式 */
public class Account {

    public static final String TYPE_COOKIE = "cookie";
    public static final String TYPE_PASSWORD = "password";

    public String id = UUID.randomUUID().toString();
    public String name = "";
    public String type = TYPE_COOKIE;
    public String cookie = "";
    public String email = "";
    public String password = "";
    /** 该账号单独指定的 OCR 地址，空则用全局设置 */
    public String ocrUrl = "";
    public boolean enabled = true;

    public String lastTime = "";
    public String lastResult = "";   // ok / fail / ""
    public String lastMessage = "";
    public String money = "";
    public String uid = "";
    /** 最近一次成功签到的日期 yyyy-MM-dd */
    public String signDate = "";

    public String displayName() {
        if (name != null && !name.trim().isEmpty()) return name.trim();
        if (email != null && !email.trim().isEmpty()) return email.trim();
        return "账号 " + (id.length() > 4 ? id.substring(0, 4) : id);
    }

    public boolean isCookieType() {
        return TYPE_PASSWORD.equals(type) ? false : true;
    }

    public String initial() {
        String n = displayName();
        return n.isEmpty() ? "?" : n.substring(0, 1).toUpperCase();
    }

    public boolean signedToday() {
        return Prefs.today().equals(signDate) && "ok".equals(lastResult);
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("name", name);
        o.put("type", type);
        o.put("cookie", cookie);
        o.put("email", email);
        o.put("password", password);
        o.put("ocrUrl", ocrUrl);
        o.put("enabled", enabled);
        o.put("lastTime", lastTime);
        o.put("lastResult", lastResult);
        o.put("lastMessage", lastMessage);
        o.put("money", money);
        o.put("uid", uid);
        o.put("signDate", signDate);
        return o;
    }

    public static Account fromJson(JSONObject o) {
        Account a = new Account();
        a.id = o.optString("id", UUID.randomUUID().toString());
        a.name = o.optString("name", "");
        a.type = o.optString("type", TYPE_COOKIE);
        a.cookie = o.optString("cookie", "");
        a.email = o.optString("email", "");
        a.password = o.optString("password", "");
        a.ocrUrl = o.optString("ocrUrl", "");
        a.enabled = o.optBoolean("enabled", true);
        a.lastTime = o.optString("lastTime", "");
        a.lastResult = o.optString("lastResult", "");
        a.lastMessage = o.optString("lastMessage", "");
        a.money = o.optString("money", "");
        a.uid = o.optString("uid", "");
        a.signDate = o.optString("signDate", "");
        return a;
    }
}
