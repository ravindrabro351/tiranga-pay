package com.tirangapay.smsgateway;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public final class PendingSyncStore {
    private static final String KEY = "items";
    private static final int MAX_ITEMS = 500;
    private static final String PREF = "firebase_pending_sync";

    private PendingSyncStore() {}

    public static synchronized void add(Context context, String utr, String amount) {
        if (context == null || utr == null || !utr.matches("^[0-9]{12}$") || amount == null || amount.trim().isEmpty()) {
            return;
        }
        SharedPreferences p = context.getSharedPreferences(PREF, 0);
        JSONArray old = read(p);
        for (int i = 0; i < old.length(); i++) {
            JSONObject o = old.optJSONObject(i);
            if (o != null && utr.equals(o.optString("utr", ""))) {
                return;
            }
        }
        JSONArray out = new JSONArray();
        for (int i = 0; i < old.length(); i++) {
            JSONObject o = old.optJSONObject(i);
            if (o != null) out.put(o);
        }
        out.put(item(utr, amount.trim()));
        while (out.length() > MAX_ITEMS) {
            JSONArray trimmed = new JSONArray();
            for (int i2 = 1; i2 < out.length(); i2++) trimmed.put(out.opt(i2));
            out = trimmed;
        }
        p.edit().putString(KEY, out.toString()).apply();
    }

    public static synchronized List<PendingItem> all(Context context) {
        List<PendingItem> list = new ArrayList<>();
        if (context == null) return list;
        JSONArray arr = read(context.getSharedPreferences(PREF, 0));
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) {
                list.add(new PendingItem(o.optString("utr", ""), o.optString("amount", "")));
            }
        }
        return list;
    }

    public static synchronized void remove(Context context, String utr) {
        if (context == null || utr == null) return;
        SharedPreferences p = context.getSharedPreferences(PREF, 0);
        JSONArray old = read(p);
        JSONArray out = new JSONArray();
        for (int i = 0; i < old.length(); i++) {
            JSONObject o = old.optJSONObject(i);
            if (o != null && !utr.equals(o.optString("utr", ""))) out.put(o);
        }
        p.edit().putString(KEY, out.toString()).apply();
    }

    private static JSONObject item(String utr, String amount) {
        JSONObject o = new JSONObject();
        try {
            o.put("utr", utr);
            o.put("amount", amount);
            o.put("queuedAt", System.currentTimeMillis());
        } catch (Exception ignored) {}
        return o;
    }

    private static JSONArray read(SharedPreferences p) {
        try {
            return new JSONArray(p.getString(KEY, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public static final class PendingItem {
        public final String utr;
        public final String amount;
        PendingItem(String utr, String amount) {
            this.utr = utr;
            this.amount = amount;
        }
    }
}
