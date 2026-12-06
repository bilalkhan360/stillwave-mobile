package com.stillwave.app;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.widget.Toast;

import java.security.MessageDigest;

public final class Util {

    private Util() {
    }

    public static int dp(Context c, float v) {
        return Math.round(c.getResources().getDisplayMetrics().density * v);
    }

    public static void toast(Context c, String msg) {
        if (c == null || msg == null) return;
        try {
            Toast.makeText(c, msg, Toast.LENGTH_SHORT).show();
        } catch (Exception ignored) {
        }
    }

    public static String fmtTime(int seconds) {
        if (seconds < 0) seconds = 0;
        int m = seconds / 60;
        int s = seconds % 60;
        return m + ":" + (s < 10 ? "0" + s : String.valueOf(s));
    }

    public static String fmtMs(int ms) {
        if (ms < 0) ms = 0;
        return fmtTime(ms / 1000);
    }

    public static String safe(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if ("\\/:*?\"<>|".indexOf(ch) >= 0) b.append('_');
            else if (ch < 32) b.append(' ');
            else b.append(ch);
        }
        String out = b.toString().trim();
        if (out.length() > 90) out = out.substring(0, 90);
        return out.isEmpty() ? "track" : out;
    }

    public static String md5(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    public static boolean online(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Exception e) {
            return true;
        }
    }
}
