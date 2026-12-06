package com.stillwave.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tiny async image loader with a memory cache and a disk cache. */
public final class ImageLoader {

    private static final LruCache<String, Bitmap> MEM =
            new LruCache<String, Bitmap>(12 * 1024 * 1024) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount();
                }
            };

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Context app;

    private ImageLoader() {
    }

    public static void init(Context c) {
        app = c.getApplicationContext();
    }

    public static void loadTrack(final ImageView iv, final Track t, final int px) {
        if (iv == null || t == null) return;
        final String key = "t:" + t.key();
        Bitmap cached = MEM.get(key);
        if (cached != null) {
            apply(iv, cached);
            return;
        }
        placeholder(iv);
        iv.setTag(key);
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                try {
                    String url = Api.picUrl(app, t);
                    if (url != null && !url.isEmpty()) bmp = fetch(url, px);
                } catch (Exception ignored) {
                }
                if (bmp == null) return;
                MEM.put(key, bmp);
                final Bitmap result = bmp;
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (key.equals(iv.getTag())) apply(iv, result);
                    }
                });
            }
        });
    }

    public static void loadUrl(final ImageView iv, final String url, final int px) {
        if (iv == null || url == null || url.isEmpty()) return;
        final String key = "u:" + url;
        Bitmap cached = MEM.get(key);
        if (cached != null) {
            apply(iv, cached);
            return;
        }
        placeholder(iv);
        iv.setTag(key);
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bmp = fetch(url, px);
                if (bmp == null) return;
                MEM.put(key, bmp);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (key.equals(iv.getTag())) apply(iv, bmp);
                    }
                });
            }
        });
    }

    private static void apply(ImageView iv, Bitmap bmp) {
        iv.setPadding(0, 0, 0, 0);
        iv.setImageTintList(null);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setImageBitmap(bmp);
    }

    private static void placeholder(ImageView iv) {
        int p = Math.round(iv.getResources().getDisplayMetrics().density * 11);
        iv.setPadding(p, p, p, p);
        iv.setImageTintList(ColorStateList.valueOf(0xFF6B6480));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageResource(R.drawable.ic_note);
    }

    public static Bitmap fetch(String url, int px) {
        if (app == null) return null;
        try {
            File dir = new File(app.getCacheDir(), "img");
            if (!dir.exists()) dir.mkdirs();
            File file = new File(dir, Util.md5(url));
            if (!file.exists() || file.length() == 0) {
                if (!download(url, file)) return null;
            }
            BitmapFactory.Options probe = new BitmapFactory.Options();
            probe.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), probe);
            int sample = 1;
            int min = Math.min(probe.outWidth, probe.outHeight);
            while (min / (sample * 2) >= px) sample *= 2;

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean download(String url, File out) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13)");
            if (conn.getResponseCode() != 200) return false;
            InputStream in = conn.getInputStream();
            File tmp = new File(out.getAbsolutePath() + ".tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            byte[] buf = new byte[16384];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 12L * 1024 * 1024) break;
                fos.write(buf, 0, n);
            }
            fos.close();
            in.close();
            return tmp.renameTo(out);
        } catch (Exception e) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static void clearCache() {
        MEM.evictAll();
        try {
            File dir = new File(app.getCacheDir(), "img");
            File[] files = dir.listFiles();
            if (files != null) for (File f : files) f.delete();
        } catch (Exception ignored) {
        }
    }
}
