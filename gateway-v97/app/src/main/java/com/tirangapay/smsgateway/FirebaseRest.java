package com.tirangapay.smsgateway;

import android.content.Context;
import android.util.Log;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

public final class FirebaseRest {
    private static String extractUtrOrUpiNumber(String body) {
        if (body == null) return "";
        java.util.regex.Matcher m1 = java.util.regex.Pattern.compile("\\(UPI\\s*:\\s*([0-9]{8,18})\\)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (m1.find()) return m1.group(1).trim();
        java.util.regex.Matcher m2 = java.util.regex.Pattern.compile("\\b(?:UPI|UTR|Ref(?:erence)?\\s*ID)\\s*[:#-]?\\s*([0-9]{8,18})\\b", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (m2.find()) return m2.group(1).trim();
        java.util.regex.Matcher m3 = java.util.regex.Pattern.compile("\\b([0-9]{12})\\b").matcher(body);
        if (m3.find()) return m3.group(1).trim();
        return "";
    }

    private static String extractCreditedOrReceivedAmount(String body) {
        if (body == null) return "";
        java.util.regex.Matcher c = java.util.regex.Pattern.compile("credited\\s+(?:for\\s+)?(?:INR|Rs\.?|₹)\\s*([0-9]+(?:\\.[0-9]{1,2})?)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (c.find()) return c.group(1).trim();
        java.util.regex.Matcher r = java.util.regex.Pattern.compile("(?:INR|Rs\.?|₹)\\s*([0-9]+(?:\\.[0-9]{1,2})?)\\s+received", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (r.find()) return r.group(1).trim();
        java.util.regex.Matcher anyAmt = java.util.regex.Pattern.compile("(?:INR|Rs\.?|₹)\\s*([0-9]+(?:\\.[0-9]{1,2})?)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(body);
        if (anyAmt.find()) return anyAmt.group(1).trim();
        return "";
    }

    private static boolean isCreditOrReceivePaymentText(String body) {
        if (body == null) return false;
        String low = body.toLowerCase(java.util.Locale.ROOT);
        boolean hasCreditOrRecv = low.contains("credited") || low.contains("received");
        boolean hasUpiOrRef = low.contains("upi") || low.contains("utr") || low.contains("ref id") || low.contains("reference");
        return hasCreditOrRecv && hasUpiOrRef;
    }

    private static final String TAG = "TirangaPayFirebase";
    private static String idToken = "";
    private static long tokenTime = 0L;

    private FirebaseRest() {}

    public static synchronized boolean ensureAnonymousAuth() {
        return ensureAnonymousAuth(false);
    }

    public static synchronized boolean ensureAnonymousAuth(boolean forceRefresh) {
        if (!forceRefresh && idToken != null && !idToken.isEmpty() && (System.currentTimeMillis() - tokenTime) < 2700000L) {
            return true;
        }
        String apiKey = BuildConfig.FIREBASE_API_KEY;
        if (apiKey == null || apiKey.trim().isEmpty()) {
            Log.e(TAG, "FIREBASE_API_KEY missing in BuildConfig.");
            return false;
        }
        HttpURLConnection c = null;
        try {
            URL u = new URL("https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=" + URLEncoder.encode(apiKey.trim(), "UTF-8"));
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(15000);
            c.setReadTimeout(15000);
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            try (OutputStream os = c.getOutputStream()) {
                os.write("{\"returnSecureToken\":true}".getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            String resp = readAll(code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream());
            if (code >= 200 && code < 300) {
                JSONObject obj = new JSONObject(resp);
                String token = obj.optString("idToken", "");
                if (!token.isEmpty()) {
                    idToken = token;
                    tokenTime = System.currentTimeMillis();
                    return true;
                }
            }
            Log.e(TAG, "Anonymous auth failed HTTP " + code);
            return false;
        } catch (Exception e) {
            Log.e(TAG, "Anonymous auth exception", e);
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public static boolean put(String utr, String amount) {
        if (utr == null || !utr.matches("^[0-9]{12}$") || amount == null || amount.trim().isEmpty()) {
            return false;
        }
        double amtVal;
        try {
            amtVal = Double.parseDouble(amount.trim());
            if (amtVal <= 0.0d) return false;
        } catch (Exception e) {
            return false;
        }

        if (!ensureAnonymousAuth(false)) return false;

        for (int attempt = 0; attempt < 3; attempt++) {
            HttpURLConnection c = null;
            try {
                if (idToken.isEmpty() && !ensureAnonymousAuth(true)) return false;
                URL u = new URL(BuildConfig.FIREBASE_RTDB_URL + "/bankSmsTransactions/" + URLEncoder.encode(utr, "UTF-8") + ".json?auth=" + URLEncoder.encode(idToken, "UTF-8"));
                c = (HttpURLConnection) u.openConnection();
                c.setRequestMethod("PUT");
                c.setDoOutput(true);
                c.setConnectTimeout(15000);
                c.setReadTimeout(15000);
                c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");

                JSONObject payload = new JSONObject();
                payload.put("utr", utr);
                payload.put("amount", amtVal);
                payload.put("receivedAt", System.currentTimeMillis());
                payload.put("source", BuildConfig.GATEWAY_SOURCE);
                payload.put("used", false);
                payload.put("status", "available");

                try (OutputStream os = c.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int code = c.getResponseCode();
                if (code >= 200 && code < 300) {
                    Log.i(TAG, "bankSmsTransactions write OK");
                    return true;
                }
                if (code == 401 || code == 403) {
                    idToken = "";
                    tokenTime = 0L;
                    if (!ensureAnonymousAuth(true)) break;
                }
                try { Thread.sleep((attempt + 1) * 800L); } catch (InterruptedException ignored) {}
            } catch (Exception e) {
                Log.e(TAG, "Transaction write exception attempt " + (attempt + 1), e);
            } finally {
                if (c != null) c.disconnect();
            }
        }
        return false;
    }

    public static void retryPending(final Context context) {
        if (context == null) return;
        new Thread(() -> {
            for (PendingSyncStore.PendingItem item : PendingSyncStore.all(context)) {
                if (FirebaseRest.put(item.utr, item.amount)) {
                    PendingSyncStore.remove(context, item.utr);
                }
            }
        }).start();
    }

    public static void warmUp() {
        new Thread(() -> FirebaseRest.ensureAnonymousAuth(false)).start();
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            return sb.toString();
        }
    }
}
