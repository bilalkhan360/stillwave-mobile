package com.stillwave.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * Client for the GD Studio music API (music-api.gdstudio.xyz).
 *
 * The web player signs every search-ish request with a CRC32 of the url-encoded
 * keyword, so we do exactly the same thing here.
 */
public final class Api {

    public static final String[] HOSTS = {
            "https://music-api.gdstudio.xyz/api.php",
            "https://music-api-cn.gdstudio.xyz/api.php",
            "https://music-api-hk.gdstudio.xyz/api.php",
            "https://music-api-us.gdstudio.xyz/api.php"
    };

    /**
     * Sources the API still serves. Tencent / Kuwo / Joox were withdrawn upstream
     * (the web player bans them too), so they are not offered here.
     */
    public static final String[] SOURCE_IDS = {
            "netease", "migu", "ytmusic", "tidal", "spotify", "qobuz", "ximalaya"
    };

    public static final String[] SOURCE_LABELS = {
            "NetEase", "Migu", "YouTube Music", "Tidal", "Spotify", "Qobuz", "Ximalaya"
    };

    private static final String UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/124.0 Mobile Safari/537.36";

    private static final Map<String, String> PIC_CACHE = new HashMap<>();

    public static class ApiException extends Exception {
        public ApiException(String message) {
            super(message);
        }
    }

    private Api() {
    }

    // ------------------------------------------------------------------ basics

    public static String labelFor(String id) {
        for (int i = 0; i < SOURCE_IDS.length; i++) {
            if (SOURCE_IDS[i].equals(id)) return SOURCE_LABELS[i];
        }
        return id;
    }

    /** encodeURIComponent equivalent. */
    public static String enc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        try {
            byte[] bytes = s.getBytes("UTF-8");
            for (byte raw : bytes) {
                int c = raw & 0xFF;
                if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                        || c == '-' || c == '_' || c == '.' || c == '!' || c == '~'
                        || c == '*' || c == '\'' || c == '(' || c == ')') {
                    b.append((char) c);
                } else {
                    b.append('%').append(String.format("%02X", c));
                }
            }
        } catch (Exception e) {
            return s;
        }
        return b.toString();
    }

    /** CRC32 hex, no zero padding - matches the web player's signature. */
    public static String sig(String s) {
        CRC32 crc = new CRC32();
        try {
            crc.update(s.getBytes("UTF-8"));
        } catch (Exception ignored) {
        }
        return Long.toHexString(crc.getValue());
    }

    private static String httpGet(String url) throws ApiException {
        return httpGet(url, 5000, 12000);
    }

    private static String httpGet(String url, int connectMs, int readMs) throws ApiException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(connectMs);
            conn.setReadTimeout(readMs);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01");
            conn.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            conn.setRequestProperty("Referer", "https://music.gdstudio.xyz/");
            conn.setInstanceFollowRedirects(true);

            int code = conn.getResponseCode();
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String body = readAll(is);

            if (code != 200) {
                throw new ApiException("HTTP " + code);
            }
            if (body == null || body.trim().isEmpty()) {
                throw new ApiException("Empty response");
            }
            String head = body.trim();
            if (head.startsWith("<")) {
                throw new ApiException("HTTP 503");
            }
            return body;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(e.getClass().getSimpleName() + ": " + e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) out.write(buf, 0, n);
        is.close();
        return new String(out.toByteArray(), "UTF-8");
    }

    /**
     * GET with mirror fallback. A hard 20s deadline keeps a dead service from
     * blocking the UI for a minute across four mirrors.
     */
    /**
     * All requests go through the hidden WebView first: that is the exact path the
     * web player uses and it is the only one Cloudflare + the signing scheme allow.
     * Direct HTTP stays as a fallback (and is still used for artwork).
     */
    private static String get(Context c, String query, String sign) throws ApiException {
        if (WebApi.isUsable()) {
            try {
                WebApi.start(c);
                String body = WebApi.get(query, sign, 25000);
                if (body != null && !body.trim().isEmpty()
                        && !body.contains("Invalid request")) {
                    return body;
                }
            } catch (Exception ignored) {
                // fall through to a direct request
            }
        }
        return getDirect(c, query + (sign == null ? "" : "&s=" + sig(sign)));
    }

    private static String getDirect(Context c, String query) throws ApiException {
        String[] hosts = Store.hosts(c);
        ApiException lastNetwork = null;
        ApiException lastHttp = null;
        long deadline = System.currentTimeMillis() + 12000;
        int attempts = 0;
        for (String host : hosts) {
            if (attempts >= 2) break;
            int remaining = (int) (deadline - System.currentTimeMillis());
            if (remaining < 1000) break;
            attempts++;
            try {
                return httpGet(host + "?" + query,
                        Math.min(4500, remaining), Math.min(10000, remaining));
            } catch (ApiException e) {
                String m = e.getMessage();
                if (m != null && m.contains("not supported")) throw e;
                if (m != null && m.startsWith("HTTP")) lastHttp = e;
                else lastNetwork = e;
            }
        }
        // an HTTP status from the service is far more informative than a
        // mirror's DNS failure, so prefer it when we have both
        throw new ApiException(friendly(lastHttp != null ? lastHttp : lastNetwork));
    }

    private static String friendly(ApiException e) {
        String m = e == null ? null : e.getMessage();
        if (m == null) return "Couldn't reach the music service.";
        if (m.contains("503") || m.contains("500") || m.contains("502")) {
            return "The music service is busy right now. Please try again in a moment.";
        }
        if (m.contains("Timeout") || m.contains("timeout")) {
            return "The connection timed out. Check your network and retry.";
        }
        if (m.contains("UnknownHost")) {
            return "Can't reach the music servers. Check your connection or try another API server in Settings.";
        }
        if (m.contains("ConnectException") || m.contains("SocketTimeout")) {
            return "The connection timed out. Check your network and retry.";
        }
        if (m.contains("not supported")) {
            return "That music source is not available right now.";
        }
        return "Couldn't reach the music service. Please try again.";
    }

    // ------------------------------------------------------------------ parsing

    private static JSONArray asArray(String body) {
        try {
            String s = body.trim();
            if (s.startsWith("[")) return new JSONArray(s);
            if (s.startsWith("{")) {
                JSONObject o = new JSONObject(s);
                String[] keys = {"result", "data", "songs", "list", "items"};
                for (String k : keys) {
                    JSONArray a = o.optJSONArray(k);
                    if (a != null) return a;
                }
            }
        } catch (Exception ignored) {
        }
        return new JSONArray();
    }

    private static String artistOf(JSONObject o) {
        Object a = o.opt("artist");
        if (a instanceof JSONArray) {
            JSONArray arr = (JSONArray) a;
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < arr.length(); i++) {
                Object v = arr.opt(i);
                String name = null;
                if (v instanceof JSONObject) name = ((JSONObject) v).optString("name", null);
                else if (v != null) name = String.valueOf(v);
                if (name != null && !name.isEmpty()) {
                    if (b.length() > 0) b.append(", ");
                    b.append(name);
                }
            }
            if (b.length() > 0) return b.toString();
        } else if (a != null) {
            String s = String.valueOf(a);
            if (!s.isEmpty() && !"null".equals(s)) return s;
        }
        JSONArray ar = o.optJSONArray("ar");
        if (ar != null) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < ar.length(); i++) {
                JSONObject x = ar.optJSONObject(i);
                if (x != null) {
                    String n = x.optString("name", "");
                    if (!n.isEmpty()) {
                        if (b.length() > 0) b.append(", ");
                        b.append(n);
                    }
                }
            }
            if (b.length() > 0) return b.toString();
        }
        return "";
    }

    private static String albumOf(JSONObject o) {
        String al = o.optString("album", "");
        if (!al.isEmpty()) return al;
        JSONObject obj = o.optJSONObject("al");
        if (obj != null) return obj.optString("name", "");
        return "";
    }

    static Track parseTrack(JSONObject o, String defaultSource) {
        if (o == null) return null;
        Track t = new Track();
        t.id = o.optString("id", "");
        if (t.id.isEmpty()) return null;
        t.name = o.optString("name", "");
        t.artist = artistOf(o);
        t.album = albumOf(o);
        t.source = o.optString("source", defaultSource);
        if (t.source.isEmpty()) t.source = defaultSource;
        t.urlId = o.optString("url_id", t.id);
        t.picId = o.optString("pic_id", "");
        t.lyricId = o.optString("lyric_id", t.id);
        if (t.urlId.isEmpty()) t.urlId = t.id;
        if (t.lyricId.isEmpty()) t.lyricId = t.id;
        if (t.picId.isEmpty()) {
            // raw NetEase objects (playlists) carry the artwork id in al.pic
            JSONObject al = o.optJSONObject("al");
            long pic = al == null ? 0L : al.optLong("pic", 0L);
            t.picId = pic > 0 ? String.valueOf(pic) : t.id;
        }

        JSONObject extra = o.optJSONObject("extra_data");
        if (extra != null) {
            t.duration = extra.optInt("duration", 0);
            t.hires = extra.optBoolean("has_hires", false);
        }
        if (t.duration <= 0) {
            int dt = o.optInt("dt", 0);
            if (dt > 0) t.duration = dt / 1000;
            else t.duration = o.optInt("duration", 0);
        }
        if (t.duration > 36000) t.duration = t.duration / 1000;
        return t;
    }

    // ----------------------------------------------------------------- endpoints

    public static List<Track> search(Context c, String keyword, String source, int page, int count)
            throws ApiException {
        String e = enc(keyword);
        String q = "types=search&count=" + count + "&source=" + enc(source)
                + "&pages=" + page + "&name=" + e;
        JSONArray arr = asArray(get(c, q, e));
        List<Track> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            Track t = parseTrack(arr.optJSONObject(i), source);
            if (t != null && !t.name.isEmpty()) out.add(t);
        }
        return out;
    }

    public static List<Playlist> searchPlaylists(Context c, String keyword, int page, int count)
            throws ApiException {
        String e = enc(keyword);
        String q = "types=search_playlist&count=" + count + "&source=netease&pages=" + page
                + "&name=" + e;
        JSONArray arr = asArray(get(c, q, e));
        List<Playlist> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Playlist p = new Playlist();
            p.id = o.optString("id", "");
            if (p.id.isEmpty()) continue;
            p.name = o.optString("name", "Playlist");
            p.cover = o.optString("cover", o.optString("coverImgUrl", o.optString("pic", "")));
            JSONObject creator = o.optJSONObject("creator");
            if (creator != null) p.creator = creator.optString("nickname", "");
            else p.creator = o.optString("creator", "");
            p.count = o.optInt("trackCount", o.optInt("count", 0));
            out.add(p);
        }
        return out;
    }

    public static Playlist playlist(Context c, String id) throws ApiException {
        String e = enc(id);
        String q = "types=playlist&id=" + e;
        String body = get(c, q, e);
        Playlist pl = new Playlist();
        pl.id = id;
        try {
            JSONObject root = new JSONObject(body);
            JSONObject p = root.optJSONObject("playlist");
            if (p == null) p = root;
            pl.name = p.optString("name", "Playlist");
            pl.cover = p.optString("coverImgUrl", p.optString("cover", ""));
            JSONObject creator = p.optJSONObject("creator");
            if (creator != null) pl.creator = creator.optString("nickname", "");
            else pl.creator = p.optString("creator", "");
            JSONArray tracks = p.optJSONArray("tracks");
            if (tracks == null) tracks = p.optJSONArray("songs");
            if (tracks != null) {
                for (int i = 0; i < tracks.length(); i++) {
                    Track t = parseTrack(tracks.optJSONObject(i), "netease");
                    if (t != null) pl.tracks.add(t);
                }
            }
            pl.count = pl.tracks.size();
        } catch (Exception e2) {
            throw new ApiException("Couldn't read that playlist.");
        }
        return pl;
    }

    /** Resolves a playable stream URL. Falls back through lower bitrates. */
    /** A resolved stream plus what we could learn about its real format. */
    public static class Stream {
        public String url = "";
        public int br = 0;            // kbps reported by the API (0 when unknown)
        public long size = 0;
        public boolean flac = false;
        public int bits = 0;          // 16 / 24, 0 when unknown
        public int sampleRate = 0;    // Hz, 0 when unknown
    }

    public static Stream trackUrl(Context c, Track t, int br) throws ApiException {
        int[] order = br >= 999 ? new int[]{999, 320, 128}
                : br >= 320 ? new int[]{320, 128} : new int[]{128};
        for (int b : order) {
            String idEnc = enc(t.urlId);
            String q = "types=url&source=" + enc(t.source) + "&id=" + idEnc + "&br=" + b;
            try {
                JSONObject o = new JSONObject(get(c, q, idEnc));
                String u = o.optString("url", "");
                if (u.isEmpty()) continue;
                Stream s = new Stream();
                s.url = absolutize(c, u);
                s.br = o.optInt("br", 0);
                s.size = o.optLong("size", 0);
                s.flac = s.url.toLowerCase().contains(".flac");
                if (s.flac) {
                    int[] info = probeFlacUrl(s.url);
                    if (info != null) {
                        s.sampleRate = info[0];
                        s.bits = info[1];
                    }
                }
                return s;
            } catch (ApiException ignored) {
                // try the next bitrate
            } catch (Exception ignored) {
            }
        }
        throw new ApiException("This song isn't available for streaming.");
    }

    /** Stream descriptor for a file already on the device. */
    public static Stream localStream(String path) {
        Stream s = new Stream();
        s.url = path;
        s.flac = path.toLowerCase().endsWith(".flac");
        if (s.flac) {
            int[] info = probeFlacFile(path);
            if (info != null) {
                s.sampleRate = info[0];
                s.bits = info[1];
            }
        }
        return s;
    }

    /** "FLAC · 24-bit · 96 kHz" or "MP3 · 320 kbps". */
    public static String describeQuality(Stream s) {
        if (s == null) return null;
        StringBuilder b = new StringBuilder(s.flac ? "FLAC" : "MP3");
        if (s.bits > 0 && s.sampleRate > 0) {
            b.append(" · ").append(s.bits).append("-bit · ").append(khz(s.sampleRate));
        } else if (s.br > 0) {
            b.append(" · ").append(s.br).append(" kbps");
        }
        return b.toString();
    }

    private static String khz(int hz) {
        double k = hz / 1000.0;
        if (Math.abs(k - Math.rint(k)) < 0.05) return ((int) Math.rint(k)) + " kHz";
        return String.format(java.util.Locale.US, "%.1f kHz", k);
    }

    /**
     * Reads the first 64 bytes of a FLAC stream (STREAMINFO lives there) to get the
     * real sample rate and bit depth. Range requests keep this to one tiny call.
     */
    private static int[] probeFlacUrl(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Range", "bytes=0-63");
            if (conn.getResponseCode() >= 400) return null;
            InputStream in = conn.getInputStream();
            byte[] buf = new byte[64];
            int n = 0, r;
            while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
            in.close();
            if (n < 42) return null;
            return parseFlacStreamInfo(buf);
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static int[] probeFlacFile(String path) {
        java.io.FileInputStream in = null;
        try {
            in = new java.io.FileInputStream(path);
            byte[] buf = new byte[64];
            int n = 0, r;
            while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
            if (n < 42) return null;
            return parseFlacStreamInfo(buf);
        } catch (Exception e) {
            return null;
        } finally {
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {
            }
        }
    }

    /** @return {sampleRate, bitsPerSample} or null when it isn't a FLAC header. */
    static int[] parseFlacStreamInfo(byte[] b) {
        if (b[0] != 'f' || b[1] != 'L' || b[2] != 'a' || b[3] != 'C') return null;
        if ((b[4] & 0x7F) != 0) return null;   // first block must be STREAMINFO
        int b18 = b[18] & 0xFF, b19 = b[19] & 0xFF, b20 = b[20] & 0xFF, b21 = b[21] & 0xFF;
        int sampleRate = (b18 << 12) | (b19 << 4) | (b20 >> 4);
        int bits = (((b20 & 0x01) << 4) | (b21 >> 4)) + 1;
        if (sampleRate <= 0 || bits < 4 || bits > 32) return null;
        return new int[]{sampleRate, bits};
    }

    public static String picUrl(Context c, Track t) throws ApiException {
        String key = t.source + ":" + t.picId;
        synchronized (PIC_CACHE) {
            String cached = PIC_CACHE.get(key);
            if (cached != null) return cached;
        }
        String picEnc = enc(t.picId);
        String q = "types=pic&source=" + enc(t.source) + "&id=" + picEnc + "&size=500";
        String u = "";
        try {
            u = new JSONObject(getDirect(c, q)).optString("url", "");
        } catch (Exception ignored) {
        }
        if (u.isEmpty()) {
            try {
                u = new JSONObject(get(c, q, picEnc)).optString("url", "");
            } catch (Exception ignored) {
            }
        }
        if (!u.isEmpty()) {
            synchronized (PIC_CACHE) {
                PIC_CACHE.put(key, u);
            }
        }
        return u;
    }

    public static Lrc lyric(Context c, Track t) throws ApiException {
        String lyricEnc = enc(t.lyricId);
        String q = "types=lyric&source=" + enc(t.source) + "&id=" + lyricEnc;
        try {
            String body = get(c, q, lyricEnc);
            JSONObject o = new JSONObject(body);
            Lrc l = Lrc.parse(o.optString("lyric", ""), o.optString("tlyric", ""));
            if (!l.isEmpty()) return l;
        } catch (Exception ignored) {
            // fall through to the public lyrics database
        }
        Lrc aux = lrclib(t);
        if (aux != null && !aux.isEmpty()) return aux;
        throw new ApiException("No lyrics found for this song.");
    }

    /** Fallback: lrclib.net, the same auxiliary source the web player uses. */
    private static Lrc lrclib(Track t) {
        try {
            String url = "https://lrclib.net/api/get?artist_name=" + enc(t.artist)
                    + "&track_name=" + enc(t.name)
                    + (t.album == null || t.album.isEmpty() ? "" : "&album_name=" + enc(t.album))
                    + (t.duration > 0 ? "&duration=" + t.duration : "");
            String body = httpGet(url);
            JSONObject o = new JSONObject(body);
            String synced = o.optString("syncedLyrics", "");
            if (synced == null || synced.trim().isEmpty()) return null;
            return Lrc.parse(synced, null);
        } catch (Exception e) {
            return null;
        }
    }

    private static String absolutize(Context c, String url) {
        if (url == null) return "";
        if (url.startsWith("http://") || url.startsWith("https://")) return url;
        String host = Store.host(c);
        int idx = host.indexOf("/api.php");
        String root = idx > 0 ? host.substring(0, idx) : "https://music-api.gdstudio.xyz";
        if (url.startsWith("/")) return root + url;
        return root + "/" + url;
    }
}
