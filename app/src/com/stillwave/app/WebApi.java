package com.stillwave.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The public API host (music-api.gdstudio.xyz) no longer returns search results, and
 * the endpoint the web player actually uses (music.gdstudio.xyz/api.php) sits behind
 * Cloudflare and validates a per-session signature produced by the site's own
 * obfuscated crc32().
 *
 * So instead of trying to reproduce all of that in Java, we keep a hidden WebView
 * parked on the site and run the same-origin fetch() inside it. The page signs the
 * request with its own crc32(), carries the Cloudflare clearance cookie and speaks
 * exactly the same dialect as the web player.
 */
public final class WebApi {

    private static final String HOME = "https://music.gdstudio.xyz/";
    private static final String TAG = "GDWEB";
    private static final long READY_TIMEOUT_MS = 15000;

    /** WebView's stock UA carries the "wv" token, which Cloudflare treats as a bot. */
    private static final String UA_CHROME =
            "Mozilla/5.0 (Linux; Android 14; Pixel 5) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/131.0.0.0 Mobile Safari/537.36";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final CountDownLatch READY = new CountDownLatch(1);
    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final Map<Integer, Pending> PENDING = new ConcurrentHashMap<>();

    private static WebView web;
    private static volatile boolean broken = false;
    private static volatile boolean started = false;
    private static volatile long startedAt = 0L;

    private WebApi() {
    }

    private static class Pending {
        final CountDownLatch latch = new CountDownLatch(1);
        volatile String body;
        volatile String error;
    }

    public static boolean isUsable() {
        return !broken;
    }

    public static void start(Context ctx) {
        if (started) return;
        started = true;
        startedAt = System.currentTimeMillis();
        final Context app = ctx.getApplicationContext();
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    CookieManager.getInstance().setAcceptCookie(true);
                    web = new WebView(app);
                    WebSettings s = web.getSettings();
                    s.setJavaScriptEnabled(true);
                    s.setDomStorageEnabled(true);
                    s.setBlockNetworkImage(true);
                    s.setUserAgentString(UA_CHROME);
                    web.addJavascriptInterface(new Bridge(), "GDNative");
                    web.setWebChromeClient(new WebChromeClient() {
                        @Override
                        public boolean onConsoleMessage(ConsoleMessage m) {
                            android.util.Log.d(TAG, "console: " + m.message());
                            return true;
                        }
                    });
                    web.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onPageFinished(WebView view, String url) {
                            waitForSigner(0);
                        }
                    });
                    web.loadUrl(HOME);
                } catch (Throwable t) {
                    broken = true;
                    READY.countDown();
                }
            }
        });
    }

    /** The page's crc32() must exist before we can sign a request. */
    private static void waitForSigner(final int attempt) {
        if (web == null) {
            READY.countDown();
            return;
        }
        web.evaluateJavascript("typeof crc32", new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                if (value != null && value.contains("function")) {
                    android.util.Log.d(TAG, "bridge ready");
                    READY.countDown();
                } else if (attempt < 25) {
                    MAIN.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            waitForSigner(attempt + 1);
                        }
                    }, 300);
                } else {
                    android.util.Log.d(TAG, "signer never appeared");
                    broken = true;
                    READY.countDown();
                }
            }
        });
    }

    public static class Bridge {
        @JavascriptInterface
        public void onResult(int id, String body) {
            Pending p = PENDING.remove(id);
            if (p != null) {
                p.body = body;
                p.latch.countDown();
            }
        }

        @JavascriptInterface
        public void onError(int id, String message) {
            Pending p = PENDING.remove(id);
            if (p != null) {
                p.error = message;
                p.latch.countDown();
            }
        }
    }

    /**
     * Runs GET /api.php inside the site's origin.
     *
     * @param query params without the signature, already url-encoded
     * @param sign  the value the page must crc32() to produce "s" (may be null)
     */
    public static String get(String query, String sign, long timeoutMs) throws Exception {
        if (broken) throw new IllegalStateException("webview unavailable");
        if (!READY.await(READY_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
            if (startedAt > 0 && System.currentTimeMillis() - startedAt > 40000) {
                broken = true;
            }
            throw new IllegalStateException("Music site did not load");
        }

        final int id = SEQ.incrementAndGet();
        final Pending p = new Pending();
        PENDING.put(id, p);

        final String js = "(function(){"
                + "var q=" + jsString(query) + ";"
                + "var sg=" + (sign == null ? "null" : jsString(sign)) + ";"
                + "if(sg!==null){try{q+='&s='+crc32(sg);}catch(e){}}"
                + "fetch('/api.php?'+q,{headers:{'X-Requested-With':'XMLHttpRequest',"
                + "'Accept':'application/json, text/javascript, */*; q=0.01'},"
                + "credentials:'include',cache:'no-store'})"
                + ".then(function(r){return r.text();})"
                + ".then(function(t){GDNative.onResult(" + id + ",t);})"
                + ".catch(function(e){GDNative.onError(" + id + ",String(e&&e.message||e));});"
                + "})()";

        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    web.evaluateJavascript(js, null);
                } catch (Throwable t) {
                    PENDING.remove(id);
                    p.error = "bridge failed";
                    p.latch.countDown();
                }
            }
        });

        if (!p.latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
            PENDING.remove(id);
            throw new IllegalStateException("Request timed out");
        }
        if (p.error != null) throw new IllegalStateException(p.error);
        if (p.body == null) throw new IllegalStateException("Empty response");
        return p.body;
    }

    private static String jsString(String s) {
        StringBuilder b = new StringBuilder("'");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\'' || c == '\\') b.append('\\').append(c);
            else if (c == '\n') b.append("\\n");
            else if (c == '\r') b.append("\\r");
            else if (c < 0x20) b.append(' ');
            else b.append(c);
        }
        return b.append('\'').toString();
    }
}
