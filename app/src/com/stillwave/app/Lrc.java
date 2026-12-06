package com.stillwave.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Minimal LRC parser with optional translation track. */
public class Lrc {

    public static class Line {
        public int time;          // ms
        public String text = "";
        public String trans = "";
    }

    public final List<Line> lines = new ArrayList<>();

    public boolean isEmpty() {
        return lines.isEmpty();
    }

    private static final Pattern TAG =
            Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");

    public static Lrc parse(String lrc, String tlrc) {
        Lrc out = new Lrc();
        if (lrc == null) lrc = "";
        String[] rows = lrc.replace("\r", "").split("\n");
        for (String row : rows) {
            Matcher m = TAG.matcher(row);
            List<Integer> times = new ArrayList<>();
            int lastEnd = 0;
            while (m.find()) {
                int min = parseInt(m.group(1));
                int sec = parseInt(m.group(2));
                String frac = m.group(3);
                int ms = 0;
                if (frac != null) {
                    if (frac.length() == 1) ms = parseInt(frac) * 100;
                    else if (frac.length() == 2) ms = parseInt(frac) * 10;
                    else ms = parseInt(frac);
                }
                times.add(min * 60000 + sec * 1000 + ms);
                lastEnd = m.end();
            }
            if (times.isEmpty()) continue;
            String text = row.substring(lastEnd).trim();
            if (text.isEmpty()) continue;
            for (int t : times) {
                Line line = new Line();
                line.time = t;
                line.text = text;
                out.lines.add(line);
            }
        }
        Collections.sort(out.lines, new Comparator<Line>() {
            @Override
            public int compare(Line a, Line b) {
                return Integer.compare(a.time, b.time);
            }
        });

        if (tlrc != null && !tlrc.trim().isEmpty()) {
            Lrc tr = parse(tlrc, null);
            for (Line t : tr.lines) {
                Line best = null;
                int bestDiff = 400;
                for (Line l : out.lines) {
                    int d = Math.abs(l.time - t.time);
                    if (d < bestDiff) {
                        bestDiff = d;
                        best = l;
                    }
                }
                if (best != null && best.trans.isEmpty()) best.trans = t.text;
            }
        }
        return out;
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return 0;
        }
    }

    /** Index of the line that should be highlighted at the given position. */
    public int indexAt(int ms) {
        if (lines.isEmpty()) return -1;
        int lo = 0, hi = lines.size() - 1, res = 0;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lines.get(mid).time <= ms) {
                res = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return res;
    }
}
