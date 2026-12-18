package com.tirangapay.smsgateway;

import android.content.Context;
import android.content.SharedPreferences;

public final class UtrDedupeStore {
    private static final String PREFS_NAME = "tiranga_utr_dedupe_v98";
    private static final String KEY_PREFIX = "utr_";

    private UtrDedupeStore() {}

    public static boolean isDuplicate(Context context, String utr) {
        if (context == null || utr == null || utr.length() != 12) return true;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.contains(KEY_PREFIX + utr);
    }

    public static void markSent(Context context, String utr) {
        if (context == null || utr == null || utr.length() != 12) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putLong(KEY_PREFIX + utr, System.currentTimeMillis()).apply();
    }
}
