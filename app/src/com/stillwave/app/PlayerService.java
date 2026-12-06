package com.stillwave.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Foreground media playback service with lock-screen controls. */
public class PlayerService extends Service {

    private static final String CHANNEL = "playback";
    private static final int NID = 0x6D75;

    private MediaPlayer mp;
    private MediaSession session;
    private AudioManager am;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService resolver = Executors.newSingleThreadExecutor();
    private final ExecutorService artPool = Executors.newCachedThreadPool();

    private int token = 0;
    private boolean prepared = false;
    private boolean pausedByFocus = false;
    private boolean noisyRegistered = false;
    private int failStreak = 0;
    private Bitmap art;

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) {
                pauseInternal();
            }
        }
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener =
            new AudioManager.OnAudioFocusChangeListener() {
                @Override
                public void onAudioFocusChange(int change) {
                    switch (change) {
                        case AudioManager.AUDIOFOCUS_LOSS:
                            pausedByFocus = false;
                            pauseInternal();
                            break;
                        case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                            pausedByFocus = PlayerCtl.playing;
                            pauseInternal();
                            break;
                        case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                            try {
                                if (mp != null) mp.setVolume(0.25f, 0.25f);
                            } catch (Exception ignored) {
                            }
                            break;
                        case AudioManager.AUDIOFOCUS_GAIN:
                            try {
                                if (mp != null) mp.setVolume(1f, 1f);
                            } catch (Exception ignored) {
                            }
                            if (pausedByFocus) {
                                pausedByFocus = false;
                                resumeInternal();
                            }
                            break;
                    }
                }
            };

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (mp != null && prepared && PlayerCtl.playing) {
                try {
                    PlayerCtl.positionMs = mp.getCurrentPosition();
                } catch (Exception ignored) {
                }
                PlayerCtl.notifyChanged();
                pushState(false);
            }
            h.postDelayed(this, 500);
        }
    };

    // -------------------------------------------------------------- lifecycle

    @Override
    public void onCreate() {
        super.onCreate();
        PlayerCtl.init(this);
        WebApi.start(this);
        PlayerCtl.service = this;
        am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        createChannel();
        initPlayer();
        initSession();
        registerNoisy();
        try {
            startForeground(NID, buildNotification());
        } catch (Exception ignored) {
        }
        h.postDelayed(ticker, 500);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (action != null) {
            switch (action) {
                case "toggle":
                    toggle();
                    break;
                case "next":
                    PlayerCtl.next(false);
                    break;
                case "prev":
                    PlayerCtl.prev();
                    break;
                case "pause":
                    pauseInternal();
                    break;
                case "stop":
                    stopPlayback();
                    break;
            }
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        token++;
        if (noisyRegistered) {
            try {
                unregisterReceiver(noisy);
            } catch (Exception ignored) {
            }
            noisyRegistered = false;
        }
        try {
            if (session != null) {
                session.setActive(false);
                session.release();
            }
        } catch (Exception ignored) {
        }
        try {
            if (mp != null) {
                mp.release();
                mp = null;
            }
        } catch (Exception ignored) {
        }
        abandonFocus();
        PlayerCtl.service = null;
        PlayerCtl.playing = false;
        PlayerCtl.notifyChanged();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ player

    private void initPlayer() {
        mp = new MediaPlayer();
        mp.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build());
        mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);

        mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            @Override
            public void onPrepared(MediaPlayer player) {
                prepared = true;
                PlayerCtl.preparing = false;
                PlayerCtl.playing = false;
                int d = 0;
                try {
                    d = player.getDuration();
                } catch (Exception ignored) {
                }
                if (d > 0) PlayerCtl.durationMs = d;
                requestFocus();
                try {
                    player.start();
                    PlayerCtl.playing = true;
                    failStreak = 0;
                } catch (Exception e) {
                    PlayerCtl.playing = false;
                }
                PlayerCtl.positionMs = 0;
                Track t = PlayerCtl.current();
                if (t != null) Store.addHistory(PlayerService.this, t);
                PlayerCtl.notifyChanged();
                pushState(true);
                updateNotification();
                loadArt();
            }
        });

        mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override
            public void onCompletion(MediaPlayer player) {
                prepared = false;
                PlayerCtl.playing = false;
                PlayerCtl.next(true);
            }
        });

        mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override
            public boolean onError(MediaPlayer player, int what, int extra) {
                prepared = false;
                handleFailure("Playback error");
                return true;
            }
        });

        mp.setOnInfoListener(new MediaPlayer.OnInfoListener() {
            @Override
            public boolean onInfo(MediaPlayer player, int what, int extra) {
                if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                    PlayerCtl.preparing = true;
                    PlayerCtl.notifyChanged();
                } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
                    PlayerCtl.preparing = false;
                    PlayerCtl.notifyChanged();
                }
                return false;
            }
        });
    }

    public void playAt(final int i) {
        final Track t = (i >= 0 && i < PlayerCtl.queue.size()) ? PlayerCtl.queue.get(i) : null;
        if (t == null) return;

        PlayerCtl.index = i;
        PlayerCtl.preparing = true;
        PlayerCtl.playing = false;
        PlayerCtl.positionMs = 0;
        PlayerCtl.durationMs = t.duration * 1000;
        PlayerCtl.lastError = null;
        PlayerCtl.quality = null;
        PlayerCtl.notifyChanged();
        pushState(true);
        updateNotification();

        final int my = ++token;
        resolver.execute(new Runnable() {
            @Override
            public void run() {
                String src = null;
                String err = null;
                String quality = null;
                try {
                    String local = Store.downloadPath(PlayerService.this, t);
                    Api.Stream stream;
                    if (local != null && new File(local).exists()) {
                        stream = Api.localStream(local);
                    } else {
                        stream = Api.trackUrl(PlayerService.this, t, Store.bitrate(PlayerService.this));
                    }
                    src = stream.url;
                    quality = Api.describeQuality(stream);
                } catch (Exception e) {
                    err = e.getMessage();
                }
                final String fSrc = src;
                final String fErr = err;
                final String fQuality = quality;
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        if (my != token) return;
                        if (fSrc == null) {
                            handleFailure(fErr == null ? "Song unavailable" : fErr);
                        } else {
                            PlayerCtl.quality = fQuality;
                            startSource(fSrc);
                        }
                    }
                });
            }
        });
    }

    private void startSource(String src) {
        try {
            mp.reset();
            prepared = false;
            mp.setDataSource(src);
            mp.prepareAsync();
        } catch (Exception e) {
            handleFailure("Couldn't open this stream");
        }
    }

    private void handleFailure(String message) {
        prepared = false;
        PlayerCtl.preparing = false;
        PlayerCtl.playing = false;
        PlayerCtl.lastError = message;
        PlayerCtl.notifyChanged();
        pushState(true);
        updateNotification();

        failStreak++;
        final int at = PlayerCtl.index;
        if (failStreak > Math.min(6, Math.max(1, PlayerCtl.queue.size()))) {
            failStreak = 0;
            Util.toast(this, "Playback failed. Try another source.");
            return;
        }
        if (PlayerCtl.queue.size() <= 1) {
            Util.toast(this, message);
            return;
        }
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (PlayerCtl.index == at) PlayerCtl.next(true);
            }
        }, 800);
    }

    public void toggle() {
        if (prepared) {
            try {
                if (mp.isPlaying()) {
                    mp.pause();
                    PlayerCtl.playing = false;
                    abandonFocus();
                } else {
                    requestFocus();
                    mp.start();
                    PlayerCtl.playing = true;
                }
            } catch (Exception ignored) {
            }
        } else if (!PlayerCtl.queue.isEmpty()) {
            playAt(PlayerCtl.index < 0 ? 0 : PlayerCtl.index);
            return;
        }
        PlayerCtl.notifyChanged();
        pushState(true);
        updateNotification();
    }

    public void pauseInternal() {
        if (prepared) {
            try {
                if (mp.isPlaying()) mp.pause();
            } catch (Exception ignored) {
            }
        }
        PlayerCtl.playing = false;
        abandonFocus();
        PlayerCtl.notifyChanged();
        pushState(true);
        updateNotification();
    }

    public void resumeInternal() {
        if (prepared) {
            requestFocus();
            try {
                mp.start();
                PlayerCtl.playing = true;
            } catch (Exception ignored) {
            }
        } else if (!PlayerCtl.queue.isEmpty()) {
            playAt(PlayerCtl.index < 0 ? 0 : PlayerCtl.index);
            return;
        }
        PlayerCtl.notifyChanged();
        pushState(true);
        updateNotification();
    }

    public void seekTo(int ms) {
        if (prepared) {
            try {
                mp.seekTo(ms);
            } catch (Exception ignored) {
            }
        }
        PlayerCtl.positionMs = ms;
        PlayerCtl.notifyChanged();
        pushState(false);
    }

    public void stopPlayback() {
        token++;
        prepared = false;
        PlayerCtl.playing = false;
        PlayerCtl.preparing = false;
        PlayerCtl.positionMs = 0;
        try {
            if (mp != null) {
                mp.reset();
            }
        } catch (Exception ignored) {
        }
        abandonFocus();
        PlayerCtl.notifyChanged();
        try {
            stopForeground(true);
        } catch (Exception ignored) {
        }
        stopSelf();
    }

    // -------------------------------------------------------------- audio focus

    private boolean requestFocus() {
        if (am == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                AudioFocusRequest req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build())
                        .setOnAudioFocusChangeListener(focusListener)
                        .setWillPauseWhenDucked(false)
                        .build();
                return am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            } else {
                return am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            }
        } catch (Exception e) {
            return false;
        }
    }

    private void abandonFocus() {
        if (am == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                AudioFocusRequest req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setOnAudioFocusChangeListener(focusListener)
                        .build();
                am.abandonAudioFocusRequest(req);
            } else {
                am.abandonAudioFocus(focusListener);
            }
        } catch (Exception ignored) {
        }
    }

    private void registerNoisy() {
        try {
            IntentFilter f = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(noisy, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(noisy, f);
            }
            noisyRegistered = true;
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------- media session

    private void initSession() {
        try {
            session = new MediaSession(this, "Stillwave");
            session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                    | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            session.setCallback(new MediaSession.Callback() {
                @Override
                public void onPlay() {
                    resumeInternal();
                }

                @Override
                public void onPause() {
                    pauseInternal();
                }

                @Override
                public void onSkipToNext() {
                    PlayerCtl.next(false);
                }

                @Override
                public void onSkipToPrevious() {
                    PlayerCtl.prev();
                }

                @Override
                public void onSeekTo(long pos) {
                    seekTo((int) pos);
                }

                @Override
                public void onStop() {
                    pauseInternal();
                }
            });
            session.setActive(true);
            pushState(true);
        } catch (Exception ignored) {
        }
    }

    private void pushState(boolean withMetadata) {
        if (session == null) return;
        try {
            int state = PlayerCtl.preparing ? PlaybackState.STATE_BUFFERING
                    : PlayerCtl.playing ? PlaybackState.STATE_PLAYING
                    : PlayerCtl.positionMs > 0 ? PlaybackState.STATE_PAUSED
                    : PlaybackState.STATE_PAUSED;
            PlaybackState.Builder b = new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY
                            | PlaybackState.ACTION_PAUSE
                            | PlaybackState.ACTION_PLAY_PAUSE
                            | PlaybackState.ACTION_SKIP_TO_NEXT
                            | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                            | PlaybackState.ACTION_SEEK_TO
                            | PlaybackState.ACTION_STOP)
                    .setState(state, PlayerCtl.positionMs, PlayerCtl.playing ? 1f : 0f);
            session.setPlaybackState(b.build());

            Track t = PlayerCtl.current();
            if (withMetadata && t != null) {
                MediaMetadata.Builder m = new MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, t.name)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
                        .putString(MediaMetadata.METADATA_KEY_ALBUM, t.album)
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, PlayerCtl.durationMs);
                if (art != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
                session.setMetadata(m.build());
            }
        } catch (Exception ignored) {
        }
    }

    private void loadArt() {
        final Track t = PlayerCtl.current();
        if (t == null) return;
        final String key = t.key();
        artPool.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bmp;
                try {
                    String url = Api.picUrl(PlayerService.this, t);
                    bmp = url.isEmpty() ? null : ImageLoader.fetch(url, 512);
                } catch (Exception e) {
                    return;
                }
                if (bmp == null) return;
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        Track cur = PlayerCtl.current();
                        if (cur != null && cur.key().equals(key)) {
                            art = bmp;
                            pushState(true);
                            updateNotification();
                        }
                    }
                });
            }
        });
    }

    // -------------------------------------------------------------- notification

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Playback",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        } catch (Exception ignored) {
        }
    }

    private PendingIntent activityIntent() {
        Intent i = new Intent(this, PlayerActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(this, 1, i, flags);
    }

    private PendingIntent serviceIntent(String action) {
        Intent i = new Intent(this, PlayerService.class).setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getService(this, action.hashCode(), i, flags);
    }

    private Notification buildNotification() {
        Track t = PlayerCtl.current();
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        b.setSmallIcon(R.drawable.ic_stat_wave)
                .setContentTitle(t != null ? t.name : "Stillwave")
                .setContentText(t != null ? t.subtitle() : "Ready to play")
                .setContentIntent(activityIntent())
                .setColor(0xFF9079FB)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setShowWhen(false)
                .setOngoing(PlayerCtl.playing);

        if (art != null) {
            try {
                b.setLargeIcon(art);
            } catch (Exception ignored) {
            }
        }

        b.addAction(android.R.drawable.ic_media_previous, "Previous", serviceIntent("prev"));
        b.addAction(PlayerCtl.playing ? android.R.drawable.ic_media_pause
                        : android.R.drawable.ic_media_play,
                PlayerCtl.playing ? "Pause" : "Play", serviceIntent("toggle"));
        b.addAction(android.R.drawable.ic_media_next, "Next", serviceIntent("next"));

        try {
            Notification.MediaStyle style = new Notification.MediaStyle()
                    .setShowActionsInCompactView(0, 1, 2);
            if (session != null) style.setMediaSession(session.getSessionToken());
            b.setStyle(style);
        } catch (Exception ignored) {
        }
        return b.build();
    }

    private void updateNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NID, buildNotification());
        } catch (Exception ignored) {
        }
    }
}
