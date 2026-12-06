package com.stillwave.app;

import java.util.ArrayList;
import java.util.List;

public class Playlist {

    public String id = "";
    public String name = "";
    public String cover = "";
    public String creator = "";
    public String source = "netease";
    public int count = 0;
    public boolean local = false;
    public List<Track> tracks = new ArrayList<>();

    public String meta() {
        StringBuilder b = new StringBuilder();
        if (creator != null && creator.length() > 0) b.append(creator);
        int n = count > 0 ? count : tracks.size();
        if (n > 0) {
            if (b.length() > 0) b.append(" · ");
            b.append(n).append(n == 1 ? " song" : " songs");
        } else if (b.length() == 0) {
            b.append("Empty playlist");
        }
        return b.toString();
    }
}
