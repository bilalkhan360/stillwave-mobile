package com.stillwave.app;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;

/**
 * A single playable track, matching the fields returned by the music API.
 */
public class Track implements Serializable {

    public String id = "";
    public String name = "";
    public String artist = "";
    public String album = "";
    public String source = "netease";
    public String urlId = "";
    public String picId = "";
    public String lyricId = "";
    public int duration = 0;          // seconds
    public boolean hires = false;
    public String localPath = null;   // set when downloaded

    public String key() {
        return source + ":" + id;
    }

    public String subtitle() {
        StringBuilder b = new StringBuilder();
        if (artist != null && artist.length() > 0) b.append(artist);
        if (album != null && album.length() > 0) {
            if (b.length() > 0) b.append(" · ");
            b.append(album);
        }
        if (b.length() == 0) b.append("Unknown artist");
        return b.toString();
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("name", name);
            o.put("artist", artist);
            o.put("album", album);
            o.put("source", source);
            o.put("url_id", urlId);
            o.put("pic_id", picId);
            o.put("lyric_id", lyricId);
            o.put("duration", duration);
            o.put("hires", hires);
            if (localPath != null) o.put("local", localPath);
        } catch (JSONException ignored) {
        }
        return o;
    }

    public static Track fromJson(JSONObject o) {
        if (o == null) return null;
        Track t = new Track();
        t.id = o.optString("id", "");
        t.name = o.optString("name", "");
        t.artist = o.optString("artist", "");
        t.album = o.optString("album", "");
        t.source = o.optString("source", "netease");
        t.urlId = o.optString("url_id", t.id);
        t.picId = o.optString("pic_id", t.id);
        t.lyricId = o.optString("lyric_id", t.id);
        t.duration = o.optInt("duration", 0);
        t.hires = o.optBoolean("hires", false);
        t.localPath = o.has("local") ? o.optString("local") : null;
        return t;
    }
}
