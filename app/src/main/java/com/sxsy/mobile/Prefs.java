package com.sxsy.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 全局设置：域名缓存、自动签到时间、OCR 地址等 */
public class Prefs {

    public static final String DEFAULT_DOMAIN = "sxsy33.com";
    public static final String PUBLISH_URL = "https://sxsy.org/";

    private static SharedPreferences sp;

    public static void init(Context c) {
        if (sp == null) {
            sp = c.getApplicationContext().getSharedPreferences("sxsy_prefs", Context.MODE_PRIVATE);
        }
    }

    private static SharedPreferences p() {
        return sp;
    }

    /** 已解析到的最新域名，没有则返回默认域名 */
    public static String host() {
        String h = p().getString("host", "");
        return (h == null || h.trim().isEmpty()) ? DEFAULT_DOMAIN : h.trim();
    }

    public static long hostTime() {
        return p().getLong("host_time", 0L);
    }

    public static void setHost(String host) {
        p().edit().putString("host", host).putLong("host_time", System.currentTimeMillis()).apply();
    }

    /** 自动从发布页获取域名（每 6 小时最多一次） */
    public static boolean autoHost() {
        return p().getBoolean("auto_host", true);
    }

    public static void setAutoHost(boolean v) {
        p().edit().putBoolean("auto_host", v).apply();
    }

    public static String ocrUrl() {
        return p().getString("ocr_url", "");
    }

    public static void setOcrUrl(String v) {
        p().edit().putString("ocr_url", v == null ? "" : v.trim()).apply();
    }

    public static boolean autoEnabled() {
        return p().getBoolean("auto_enabled", false);
    }

    public static void setAutoEnabled(boolean v) {
        p().edit().putBoolean("auto_enabled", v).apply();
    }

    /** 多个时间点，格式 HH:mm */
    public static List<String> times() {
        String raw = p().getString("times", "09:10,20:10");
        List<String> out = new ArrayList<>();
        if (raw != null) {
            for (String s : raw.split(",")) {
                s = s.trim();
                if (!s.isEmpty()) out.add(s);
            }
        }
        if (out.isEmpty()) out.add("09:10");
        return out;
    }

    public static void setTimes(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) {
            if (sb.length() > 0) sb.append(',');
            sb.append(s);
        }
        p().edit().putString("times", sb.toString()).apply();
    }

    public static boolean notifyEnabled() {
        return p().getBoolean("notify", true);
    }

    public static void setNotify(boolean v) {
        p().edit().putBoolean("notify", v).apply();
    }

    /** 每天首次打开自动补签 */
    public static boolean catchUp() {
        return p().getBoolean("catch_up", true);
    }

    public static void setCatchUp(boolean v) {
        p().edit().putBoolean("catch_up", v).apply();
    }

    public static String lastCatchUpDate() {
        return p().getString("catch_up_date", "");
    }

    public static void setLastCatchUpDate(String d) {
        p().edit().putString("catch_up_date", d).apply();
    }

    public static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date());
    }

    public static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date());
    }
}
