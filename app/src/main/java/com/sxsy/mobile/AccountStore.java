package com.sxsy.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 账号列表持久化（应用私有目录，卸载即清除） */
public class AccountStore {

    private static SharedPreferences sp;

    public static void init(Context c) {
        if (sp == null) {
            sp = c.getApplicationContext().getSharedPreferences("sxsy_accounts", Context.MODE_PRIVATE);
        }
    }

    private static SharedPreferences p() {
        if (sp == null) throw new IllegalStateException("AccountStore 未初始化");
        return sp;
    }

    public static List<Account> list() {
        List<Account> out = new ArrayList<>();
        String raw = p().getString("list", "[]");
        try {
            JSONArray arr = new JSONArray(raw == null ? "[]" : raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(Account.fromJson(o));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static void saveAll(List<Account> list) {
        JSONArray arr = new JSONArray();
        for (Account a : list) {
            try {
                arr.put(a.toJson());
            } catch (Exception ignored) {
            }
        }
        p().edit().putString("list", arr.toString()).apply();
    }

    public static void upsert(Account account) {
        List<Account> all = list();
        boolean found = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(account.id)) {
                all.set(i, account);
                found = true;
                break;
            }
        }
        if (!found) all.add(account);
        saveAll(all);
    }

    public static void delete(String id) {
        List<Account> all = list();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(id)) {
                all.remove(i);
                break;
            }
        }
        saveAll(all);
    }

    public static Account find(String id) {
        for (Account a : list()) {
            if (a.id.equals(id)) return a;
        }
        return null;
    }

    public static int countEnabled() {
        int n = 0;
        for (Account a : list()) if (a.enabled) n++;
        return n;
    }

    public static int countSignedToday() {
        int n = 0;
        for (Account a : list()) if (a.enabled && a.signedToday()) n++;
        return n;
    }

    public static List<Account> exportEnabled() {
        return list();
    }
}
