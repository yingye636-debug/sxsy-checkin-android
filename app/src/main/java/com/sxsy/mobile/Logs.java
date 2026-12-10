package com.sxsy.mobile;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 按天存储的运行日志，一行一条：时间|级别|账号|内容 */
public class Logs {

    public static final String LEVEL_OK = "OK";
    public static final String LEVEL_ERR = "ERR";
    public static final String LEVEL_INFO = "INFO";

    private static File dir;
    private static final Object LOCK = new Object();

    public static void init(Context c) {
        dir = new File(c.getApplicationContext().getFilesDir(), "logs");
        if (!dir.exists()) dir.mkdirs();
    }

    public static class Entry {
        public String date;
        public String time;
        public String level;
        public String account;
        public String message;

        public boolean isOk() {
            return LEVEL_OK.equals(level);
        }
    }

    public static void write(String level, String account, String message) {
        if (dir == null) return;
        synchronized (LOCK) {
            Date now = new Date();
            String day = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(now);
            String ts = new SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(now);
            String line = ts + "|" + level + "|" + clean(account) + "|" + clean(message);
            File f = new File(dir, day + ".log");
            try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f, true), "UTF-8")) {
                w.write(line);
                w.write("\n");
            } catch (Exception ignored) {
            }
        }
    }

    private static String clean(String s) {
        if (s == null) return "";
        return s.replace("\n", " ").replace("|", "/").trim();
    }

    /** 返回近若干天的日志，新的在前 */
    public static List<Entry> load(int days) {
        List<Entry> out = new ArrayList<>();
        if (dir == null) return out;
        File[] files = dir.listFiles();
        if (files == null) return out;
        List<File> list = new ArrayList<>();
        for (File f : files) {
            if (f.getName().endsWith(".log")) list.add(f);
        }
        list.sort((a, b) -> b.getName().compareTo(a.getName()));
        synchronized (LOCK) {
            for (int i = 0; i < list.size() && i < days; i++) {
                File f = list.get(i);
                String date = f.getName().replace(".log", "");
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(new FileInputStream(f), "UTF-8"))) {
                    String line;
                    List<Entry> oneDay = new ArrayList<>();
                    while ((line = r.readLine()) != null) {
                        String[] parts = line.split("\\|", 4);
                        if (parts.length < 4) continue;
                        Entry e = new Entry();
                        e.date = date;
                        e.time = parts[0];
                        e.level = parts[1];
                        e.account = parts[2];
                        e.message = parts[3];
                        oneDay.add(e);
                    }
                    for (int k = oneDay.size() - 1; k >= 0; k--) out.add(oneDay.get(k));
                } catch (Exception ignored) {
                }
            }
        }
        return out;
    }

    public static void clear() {
        if (dir == null) return;
        synchronized (LOCK) {
            File[] files = dir.listFiles();
            if (files == null) return;
            for (File f : files) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }
}
