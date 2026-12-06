package com.stillwave.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Saves a track to the app's private music folder and remembers it for offline play. */
public final class Downloader {

    public interface Callback {
        void onFinished(Track track, boolean ok);
    }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final AtomicInteger SEQ = new AtomicInteger(7000);
    private static final String CHANNEL = "downloads";

    private Downloader() {
    }

    public static void download(final Context ctx, final Track t, final Callback cb) {
        if (ctx == null || t == null) return;
        final Context app = ctx.getApplicationContext();
        if (Store.isDownloaded(app, t)) {
            if (cb != null) cb.onFinished(t, true);
            return;
        }
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                try {
                    String url = Api.trackUrl(app, t, Store.bitrate(app)).url;
                    File dir = app.getExternalFilesDir("Music");
                    if (dir == null) dir = new File(app.getFilesDir(), "Music");
                    if (!dir.exists()) dir.mkdirs();
                    String ext = url.contains(".flac") ? ".flac" : url.contains(".m4a") ? ".m4a" : ".mp3";
                    File out = new File(dir, Util.safe(t.artist + " - " + t.name) + ext);
                    File tmp = new File(out.getAbsolutePath() + ".part");

                    ok = fetch(app, url, tmp, t);
                    if (ok && tmp.renameTo(out)) {
                        Store.addDownload(app, t, out.getAbsolutePath());
                        notifyDone(app, t, true);
                    } else {
                        tmp.delete();
                        notifyDone(app, t, false);
                    }
                } catch (Exception e) {
                    notifyDone(app, t, false);
                }
                final boolean result = ok;
                if (cb != null) {
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                        @Override
                        public void run() {
                            cb.onFinished(t, result);
                        }
                    });
                }
            }
        });
    }

    private static boolean fetch(Context app, String url, File out, Track t) {
        HttpURLConnection conn = null;
        FileOutputStream fos = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13)");
            if (conn.getResponseCode() != 200) return false;
            long total = conn.getContentLength();
            InputStream in = conn.getInputStream();
            fos = new FileOutputStream(out);
            byte[] buf = new byte[32768];
            int n;
            long done = 0;
            int lastPct = -1;
            while ((n = in.read(buf)) > 0) {
                fos.write(buf, 0, n);
                done += n;
                if (total > 0) {
                    int pct = (int) (done * 100 / total);
                    if (pct / 5 != lastPct / 5) {
                        lastPct = pct;
                        notifyProgress(app, t, pct);
                    }
                }
            }
            fos.flush();
            fos.close();
            fos = null;
            in.close();
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            try {
                if (fos != null) fos.close();
            } catch (Exception ignored) {
            }
            if (conn != null) conn.disconnect();
        }
    }

    private static void ensureChannel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Downloads",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
    }

    private static Notification.Builder builder(Context c) {
        if (Build.VERSION.SDK_INT >= 26) return new Notification.Builder(c, CHANNEL);
        return new Notification.Builder(c);
    }

    private static void notifyProgress(Context c, Track t, int pct) {
        try {
            ensureChannel(c);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Notification n = builder(c)
                    .setSmallIcon(R.drawable.ic_stat_wave)
                    .setContentTitle("Downloading " + t.name)
                    .setContentText(pct + "%")
                    .setProgress(100, pct, false)
                    .setOngoing(true)
                    .setShowWhen(false)
                    .build();
            nm.notify(SEQ.get() + Math.abs(t.key().hashCode() % 100), n);
        } catch (Exception ignored) {
        }
    }

    private static void notifyDone(Context c, Track t, boolean ok) {
        try {
            ensureChannel(c);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            int id = SEQ.get() + Math.abs(t.key().hashCode() % 100);
            Notification n = builder(c)
                    .setSmallIcon(R.drawable.ic_stat_wave)
                    .setContentTitle(ok ? "Downloaded" : "Download failed")
                    .setContentText(t.name)
                    .setShowWhen(false)
                    .setAutoCancel(true)
                    .build();
            nm.notify(id, n);
        } catch (Exception ignored) {
        }
    }

    private static PendingIntent noop(Context c) {
        Intent i = new Intent(c, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(c, 9, i, flags);
    }
}
