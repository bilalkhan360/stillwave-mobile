package com.stillwave.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * All local state: settings, favourites, playlists, history and downloads.
 * Backed by SharedPreferences so it survives app restarts without a database.
 */
public final class Store {

    private static final String PREFS = "gdmusic";
    private static final String K_FAV = "favorites";
    private static final String K_HIST = "history";
    private static final String K_PLAYLISTS = "playlists";
    private static final String K_DOWNLOADS = "downloads";

    private Store() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- settings

    public static String source(Context c) {
        return sp(c).getString("source", "netease");
    }

    public static void setSource(Context c, String s) {
        sp(c).edit().putString("source", s).apply();
    }

    /** 128, 320 or 999 (lossless where the source supports it). */
    public static int bitrate(Context c) {
        return sp(c).getInt("bitrate", 320);
    }

    public static void setBitrate(Context c, int br) {
        sp(c).edit().putInt("bitrate", br).apply();
    }

    public static String host(Context c) {
        return sp(c).getString("host", Api.HOSTS[0]);
    }

    public static void setHost(Context c, String h) {
        sp(c).edit().putString("host", h).apply();
    }

    /** Configured host first, then every other mirror as a fallback. */
    public static String[] hosts(Context c) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        set.add(host(c));
        for (String h : Api.HOSTS) set.add(h);
        return set.toArray(new String[0]);
    }

    // --------------------------------------------------------------- favourites

    public static List<Track> favorites(Context c) {
        return readTracks(sp(c).getString(K_FAV, "[]"));
    }

    public static boolean isFavorite(Context c, Track t) {
        if (t == null) return false;
        for (Track x : favorites(c)) if (x.key().equals(t.key())) return true;
        return false;
    }

    /** Returns true when the track is now a favourite. */
    public static boolean toggleFavorite(Context c, Track t) {
        if (t == null) return false;
        List<Track> list = favorites(c);
        boolean removed = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).key().equals(t.key())) {
                list.remove(i);
                removed = true;
                break;
            }
        }
        if (!removed) list.add(0, t);
        writeTracks(K_FAV, list, c);
        return !removed;
    }

    // ------------------------------------------------------------------ history

    public static void addHistory(Context c, Track t) {
        if (t == null) return;
        List<Track> list = history(c);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).key().equals(t.key())) {
                list.remove(i);
                break;
            }
        }
        list.add(0, t);
        while (list.size() > 120) list.remove(list.size() - 1);
        writeTracks(K_HIST, list, c);
    }

    public static List<Track> history(Context c) {
        return readTracks(sp(c).getString(K_HIST, "[]"));
    }

    public static void clearHistory(Context c) {
        sp(c).edit().putString(K_HIST, "[]").apply();
    }

    // ---------------------------------------------------------------- playlists

    public static List<String> playlistNames(Context c) {
        List<String> out = new ArrayList<>();
        try {
            JSONObject all = new JSONObject(sp(c).getString(K_PLAYLISTS, "{}"));
            JSONArray names = all.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) out.add(names.getString(i));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static List<Track> playlistTracks(Context c, String name) {
        try {
            JSONObject all = new JSONObject(sp(c).getString(K_PLAYLISTS, "{}"));
            return readTracks(all.optJSONArray(name) == null ? "[]" : all.getJSONArray(name).toString());
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public static boolean createPlaylist(Context c, String name) {
        name = name == null ? "" : name.trim();
        if (name.isEmpty()) return false;
        try {
            JSONObject all = new JSONObject(sp(c).getString(K_PLAYLISTS, "{}"));
            if (all.has(name)) return false;
            all.put(name, new JSONArray());
            sp(c).edit().putString(K_PLAYLISTS, all.toString()).apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static void deletePlaylist(Context c, String name) {
        try {
            JSONObject all = new JSONObject(sp(c).getString(K_PLAYLISTS, "{}"));
            all.remove(name);
            sp(c).edit().putString(K_PLAYLISTS, all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static void renamePlaylist(Context c, String from, String to) {
        to = to == null ? "" : to.trim();
        if (to.isEmpty()) return;
        try {
            JSONObject all = new JSONObject(sp(c).getString(K_PLAYLISTS, "{}"));
            if (!all.has(from) || all.has(to)) return;
            Object v = all.remove(from);
            all.put(to, v);
            sp(c).edit().putString(K_PLAYLISTS, all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static void addToPlaylist(Context c, String name, Track t) {
        if (t == null) return;
        try {
            JSONObject all = new JSONObject(sp(c).getString(K_PLAYLISTS, "{}"));
            JSONArray arr = all.optJSONArray(name);
            if (arr == null) arr = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                Track x = Track.fromJson(arr.optJSONObject(i));
                if (x != null && x.key().equals(t.key())) return;
            }
            arr.put(t.toJson());
            all.put(name, arr);
            sp(c).edit().putString(K_PLAYLISTS, all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static void removeFromPlaylist(Context c, String name, Track t) {
        try {
            JSONObject all = new JSONObject(sp(c).getString(K_PLAYLISTS, "{}"));
            JSONArray arr = all.optJSONArray(name);
            if (arr == null) return;
            JSONArray out = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                Track x = Track.fromJson(arr.optJSONObject(i));
                if (x == null || !x.key().equals(t.key())) out.put(arr.get(i));
            }
            all.put(name, out);
            sp(c).edit().putString(K_PLAYLISTS, all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- downloads

    public static void addDownload(Context c, Track t, String path) {
        if (t == null || path == null) return;
        try {
            JSONArray arr = new JSONArray(sp(c).getString(K_DOWNLOADS, "[]"));
            JSONArray out = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                if (!t.key().equals(o.optString("key"))) out.put(o);
            }
            JSONObject entry = new JSONObject();
            entry.put("key", t.key());
            entry.put("path", path);
            entry.put("track", t.toJson());
            out.put(entry);
            sp(c).edit().putString(K_DOWNLOADS, out.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static String downloadPath(Context c, Track t) {
        if (t == null) return null;
        try {
            JSONArray arr = new JSONArray(sp(c).getString(K_DOWNLOADS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && t.key().equals(o.optString("key"))) {
                    String p = o.optString("path");
                    if (p != null && !p.isEmpty()) return p;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static boolean isDownloaded(Context c, Track t) {
        String p = downloadPath(c, t);
        return p != null && new java.io.File(p).exists();
    }

    public static List<Track> downloads(Context c) {
        List<Track> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp(c).getString(K_DOWNLOADS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Track t = Track.fromJson(o.optJSONObject("track"));
                if (t == null) continue;
                String p = o.optString("path");
                if (p == null || !new java.io.File(p).exists()) continue;
                t.localPath = p;
                out.add(t);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static void removeDownload(Context c, Track t) {
        try {
            JSONArray arr = new JSONArray(sp(c).getString(K_DOWNLOADS, "[]"));
            JSONArray out = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                if (t.key().equals(o.optString("key"))) {
                    String p = o.optString("path");
                    if (p != null && !p.isEmpty()) new java.io.File(p).delete();
                } else {
                    out.put(o);
                }
            }
            sp(c).edit().putString(K_DOWNLOADS, out.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------ helpers

    private static List<Track> readTracks(String json) {
        List<Track> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                Track t = Track.fromJson(arr.optJSONObject(i));
                if (t != null && t.id != null && !t.id.isEmpty()) out.add(t);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void writeTracks(String key, List<Track> list, Context c) {
        JSONArray arr = new JSONArray();
        for (Track t : list) arr.put(t.toJson());
        sp(c).edit().putString(key, arr.toString()).apply();
    }
}
