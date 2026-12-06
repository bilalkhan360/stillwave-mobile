package com.stillwave.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

public class PlayerActivity extends Activity {

    private ImageView cover, back, queueBtn, play, prev, next, shuffle, repeat,
            fav, download, lyricToggle, add, more;
    private ProgressBar spinner;
    private LrcView lyrics;
    private TextView song, artist, pos, dur, repeatOne, quality;
    private SeekBar seek;

    private boolean lyricMode = false;
    private boolean userSeeking = false;
    private String coverKey = null;
    private String lrcKey = null;
    private Lrc loadedLrc;

    private final PlayerCtl.Listener listener = new PlayerCtl.Listener() {
        @Override
        public void onPlayerState() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    refresh();
                }
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        PlayerCtl.init(getApplicationContext());
        ImageLoader.init(getApplicationContext());
        setContentView(R.layout.activity_player);

        cover = (ImageView) findViewById(R.id.player_cover);
        back = (ImageView) findViewById(R.id.player_back);
        queueBtn = (ImageView) findViewById(R.id.player_queue);
        play = (ImageView) findViewById(R.id.player_play);
        prev = (ImageView) findViewById(R.id.player_prev);
        next = (ImageView) findViewById(R.id.player_next);
        shuffle = (ImageView) findViewById(R.id.player_shuffle);
        repeat = (ImageView) findViewById(R.id.player_repeat);
        repeatOne = (TextView) findViewById(R.id.player_repeat_one);
        quality = (TextView) findViewById(R.id.player_quality);
        fav = (ImageView) findViewById(R.id.player_fav);
        download = (ImageView) findViewById(R.id.player_download);
        lyricToggle = (ImageView) findViewById(R.id.player_lyric_toggle);
        add = (ImageView) findViewById(R.id.player_add);
        more = (ImageView) findViewById(R.id.player_more);
        spinner = (ProgressBar) findViewById(R.id.player_spinner);
        lyrics = (LrcView) findViewById(R.id.player_lyrics);
        song = (TextView) findViewById(R.id.player_song);
        artist = (TextView) findViewById(R.id.player_artist);
        pos = (TextView) findViewById(R.id.player_pos);
        dur = (TextView) findViewById(R.id.player_dur);
        seek = (SeekBar) findViewById(R.id.player_seek);

        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PlayerCtl.toggle();
            }
        });
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PlayerCtl.prev();
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PlayerCtl.next(false);
            }
        });

        shuffle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PlayerCtl.setShuffle(!PlayerCtl.shuffle);
                Util.toast(PlayerActivity.this, PlayerCtl.shuffle ? "Shuffle on" : "Shuffle off");
            }
        });

        repeat.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PlayerCtl.cycleRepeat();
                String msg = PlayerCtl.repeat == PlayerCtl.REPEAT_ONE ? "Repeat one"
                        : PlayerCtl.repeat == PlayerCtl.REPEAT_ALL ? "Repeat all" : "Repeat off";
                Util.toast(PlayerActivity.this, msg);
            }
        });

        fav.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Track t = PlayerCtl.current();
                if (t == null) return;
                boolean on = Store.toggleFavorite(PlayerActivity.this, t);
                Util.toast(PlayerActivity.this, on ? "Added to favourites" : "Removed from favourites");
                updateFav();
            }
        });

        download.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final Track t = PlayerCtl.current();
                if (t == null) return;
                if (Store.isDownloaded(PlayerActivity.this, t)) {
                    Util.toast(PlayerActivity.this, "Already downloaded");
                    return;
                }
                Util.toast(PlayerActivity.this, "Downloading\u2026");
                Downloader.download(PlayerActivity.this, t, new Downloader.Callback() {
                    @Override
                    public void onFinished(Track track, boolean ok) {
                        Util.toast(PlayerActivity.this, ok ? "Saved for offline play" : "Download failed");
                    }
                });
            }
        });

        lyricToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setLyricMode(!lyricMode);
            }
        });

        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Track t = PlayerCtl.current();
                if (t != null) Menus.pickPlaylist(PlayerActivity.this, t);
            }
        });

        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Track t = PlayerCtl.current();
                if (t != null) Menus.trackMenu(PlayerActivity.this, t, new Runnable() {
                    @Override
                    public void run() {
                        updateFav();
                    }
                });
            }
        });

        queueBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showQueue();
            }
        });

        lyrics.setSeekListener(new LrcView.OnSeekListener() {
            @Override
            public void onSeek(int ms) {
                PlayerCtl.seekTo(ms);
            }
        });

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    int total = PlayerCtl.durationMs;
                    pos.setText(Util.fmtMs((int) ((long) total * progress / 1000)));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                userSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                userSeeking = false;
                int total = PlayerCtl.durationMs;
                PlayerCtl.seekTo((int) ((long) total * bar.getProgress() / 1000));
            }
        });

        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        PlayerCtl.addListener(listener);
        refresh();
    }

    @Override
    protected void onPause() {
        PlayerCtl.removeListener(listener);
        super.onPause();
    }

    private void setLyricMode(boolean on) {
        lyricMode = on;
        lyrics.setVisibility(on ? View.VISIBLE : View.GONE);
        cover.setVisibility(on ? View.GONE : View.VISIBLE);
        lyricToggle.setColorFilter(on ? 0xFF9079FB : 0xFF9A93B0);
        if (on) {
            Track t = PlayerCtl.current();
            if (t != null) loadLyrics(t);
            lyrics.setPosition(PlayerCtl.positionMs);
        }
    }

    private void updateFav() {
        Track t = PlayerCtl.current();
        boolean isFav = t != null && Store.isFavorite(this, t);
        fav.setColorFilter(isFav ? 0xFF9079FB : 0xFF9A93B0);
        fav.setImageResource(isFav ? R.drawable.ic_heart : R.drawable.ic_heart);
    }


    private void refresh() {
        Track t = PlayerCtl.current();
        if (t == null) {
            finish();
            return;
        }

        song.setText(t.name);
        artist.setText(t.subtitle());

        if (PlayerCtl.quality != null && !PlayerCtl.quality.isEmpty()) {
            quality.setText(PlayerCtl.quality);
            quality.setVisibility(View.VISIBLE);
        } else {
            quality.setVisibility(View.GONE);
        }

        boolean prep = PlayerCtl.preparing;
        spinner.setVisibility(prep ? View.VISIBLE : View.GONE);
        play.setVisibility(prep ? View.INVISIBLE : View.VISIBLE);
        play.setImageResource(PlayerCtl.playing ? R.drawable.ic_pause : R.drawable.ic_play);

        int total = PlayerCtl.durationMs > 0 ? PlayerCtl.durationMs : t.duration * 1000;
        int current = Math.min(PlayerCtl.positionMs, total);
        dur.setText(Util.fmtMs(total));
        if (!userSeeking) {
            pos.setText(Util.fmtMs(current));
            seek.setProgress(total > 0 ? (int) Math.min(1000, (long) current * 1000 / total) : 0);
        }

        shuffle.setColorFilter(PlayerCtl.shuffle ? 0xFF9079FB : 0xFF9A93B0);
        repeat.setColorFilter(PlayerCtl.repeat != PlayerCtl.REPEAT_OFF ? 0xFF9079FB : 0xFF9A93B0);
        repeatOne.setVisibility(PlayerCtl.repeat == PlayerCtl.REPEAT_ONE ? View.VISIBLE : View.GONE);
        updateFav();

        if (!t.key().equals(coverKey)) {
            coverKey = t.key();
            ImageLoader.loadTrack(cover, t, 640);
        }

        if (lyricMode) {
            loadLyrics(t);
            lyrics.setPosition(PlayerCtl.positionMs);
        }
    }

    private void loadLyrics(final Track t) {
        if (t.key().equals(lrcKey)) return;
        lrcKey = t.key();
        loadedLrc = null;
        lyrics.clear();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final Lrc l = Api.lyric(getApplicationContext(), t);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (t.key().equals(lrcKey)) {
                                loadedLrc = l;
                                lyrics.setLrc(l);
                                lyrics.setPosition(PlayerCtl.positionMs);
                            }
                        }
                    });
                } catch (Exception ignored) {
                }
            }
        }).start();
    }

    private void showQueue() {
        if (PlayerCtl.queue.isEmpty()) {
            Util.toast(this, "Queue is empty");
            return;
        }
        String[] items = new String[PlayerCtl.queue.size()];
        for (int i = 0; i < items.length; i++) {
            Track t = PlayerCtl.queue.get(i);
            items[i] = (i == PlayerCtl.index ? "\u25B6  " : "     ") + t.name + "\n     " + t.artist;
        }
        new AlertDialog.Builder(this, R.style.Dialog)
                .setTitle("Up next")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        PlayerCtl.play(PlayerCtl.queue, which);
                    }
                })
                .setPositiveButton("Clear queue", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        PlayerCtl.queue.clear();
                        PlayerCtl.index = -1;
                        PlayerCtl.pause();
                        PlayerCtl.notifyChanged();
                        finish();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }
}
