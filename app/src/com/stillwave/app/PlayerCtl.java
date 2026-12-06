package com.stillwave.app;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Shared playback state. The UI reads this directly; PlayerService keeps it up to
 * date. Everything runs in one process, so plain statics are enough.
 */
public final class PlayerCtl {

    public static final int REPEAT_OFF = 0;
    public static final int REPEAT_ALL = 1;
    public static final int REPEAT_ONE = 2;

    public interface Listener {
        void onPlayerState();
    }

    public static final List<Track> queue = new ArrayList<>();
    public static int index = -1;
    public static boolean playing = false;
    public static boolean preparing = false;
    public static boolean shuffle = false;
    public static int repeat = REPEAT_OFF;
    public static int positionMs = 0;
    public static int durationMs = 0;
    public static String lastError = null;
    /** e.g. "FLAC · 24-bit · 96 kHz" for the current track, null when unknown. */
    public static String quality = null;

    public static PlayerService service;

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static Context app;
    private static int retries = 0;

    private PlayerCtl() {
    }

    public static void init(Context c) {
        if (app == null) app = c.getApplicationContext();
    }

    public static Context app() {
        return app;
    }

    public static void addListener(Listener l) {
        if (l != null && !LISTENERS.contains(l)) LISTENERS.add(l);
    }

    public static void removeListener(Listener l) {
        LISTENERS.remove(l);
    }

    public static void notifyChanged() {
        for (Listener l : LISTENERS) {
            try {
                l.onPlayerState();
            } catch (Exception ignored) {
            }
        }
    }

    public static Track current() {
        if (index >= 0 && index < queue.size()) return queue.get(index);
        return null;
    }

    public static boolean isPlaying() {
        return playing;
    }

    public static void play(List<Track> tracks, int start) {
        if (tracks == null || tracks.isEmpty()) return;
        List<Track> copy = new ArrayList<>(tracks);
        queue.clear();
        queue.addAll(copy);
        if (start < 0 || start >= queue.size()) start = 0;
        index = start;
        lastError = null;
        preparing = true;
        playing = false;
        positionMs = 0;
        durationMs = queue.get(start).duration * 1000;
        ensureService();
        retries = 0;
        H.post(pump);
        notifyChanged();
    }

    private static final Runnable pump = new Runnable() {
        @Override
        public void run() {
            if (service != null) {
                service.playAt(index);
            } else if (retries++ < 80) {
                H.postDelayed(this, 50);
            } else {
                retries = 0;
                preparing = false;
                Util.toast(app, "Player didn't start. Please try again.");
                notifyChanged();
            }
        }
    };

    public static void ensureService() {
        if (app == null) return;
        try {
            Intent i = new Intent(app, PlayerService.class);
            if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i);
            else app.startService(i);
        } catch (Exception ignored) {
        }
    }

    public static void toggle() {
        if (service == null) {
            if (!queue.isEmpty()) play(queue, Math.max(0, index));
            return;
        }
        service.toggle();
    }

    public static void pause() {
        if (service != null) service.pauseInternal();
    }

    public static void resume() {
        if (service != null) service.resumeInternal();
    }

    public static void next(boolean auto) {
        int n = nextIndex(auto);
        if (n < 0) {
            if (service != null) service.pauseInternal();
            positionMs = 0;
            notifyChanged();
            return;
        }
        index = n;
        if (service != null) service.playAt(n);
        else play(queue, n);
    }

    public static void next() {
        next(false);
    }

    public static void prev() {
        if (positionMs > 4000 && service != null) {
            service.seekTo(0);
            return;
        }
        if (queue.isEmpty()) return;
        int n = index - 1;
        if (n < 0) n = repeat == REPEAT_ALL ? queue.size() - 1 : 0;
        index = n;
        if (service != null) service.playAt(n);
        else play(queue, n);
    }

    private static int nextIndex(boolean auto) {
        int size = queue.size();
        if (size == 0) return -1;
        if (auto && repeat == REPEAT_ONE) return index;
        if (shuffle && size > 1) {
            Random r = new Random();
            int n;
            int guard = 0;
            do {
                n = r.nextInt(size);
            } while (n == index && guard++ < 20);
            return n;
        }
        if (index + 1 < size) return index + 1;
        if (repeat == REPEAT_ALL) return 0;
        return -1;
    }

    public static void seekTo(int ms) {
        if (service != null) service.seekTo(ms);
        else {
            positionMs = ms;
            notifyChanged();
        }
    }

    public static void setShuffle(boolean on) {
        shuffle = on;
        notifyChanged();
    }

    public static void cycleRepeat() {
        repeat = (repeat + 1) % 3;
        notifyChanged();
    }

    public static void addNext(Track t) {
        if (t == null) return;
        int at = Math.min(queue.size(), Math.max(0, index + 1));
        queue.add(at, t);
        notifyChanged();
    }

    public static void enqueue(Track t) {
        if (t == null) return;
        queue.add(t);
        notifyChanged();
    }

    public static void removeAt(int i) {
        if (i < 0 || i >= queue.size()) return;
        queue.remove(i);
        if (i < index) index--;
        else if (i == index) {
            if (queue.isEmpty()) {
                index = -1;
                playing = false;
                if (service != null) service.stopPlayback();
            } else {
                index = Math.min(index, queue.size() - 1);
                if (service != null) service.playAt(index);
            }
        }
        notifyChanged();
    }
}
