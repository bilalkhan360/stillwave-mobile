package com.stillwave.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class PlaylistActivity extends Activity {

    private String id;
    private String name;
    private String cover;
    private String creator;
    private boolean local;

    private final List<Track> tracks = new ArrayList<>();
    private TrackAdapter adapter;

    private ImageView coverView;
    private TextView nameView, metaView, barTitle;
    private ListView list;
    private LinearLayout state;
    private ProgressBar progress;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        PlayerCtl.init(getApplicationContext());
        ImageLoader.init(getApplicationContext());
        setContentView(R.layout.activity_playlist);

        Intent it = getIntent();
        id = it.getStringExtra("id");
        name = it.getStringExtra("name");
        cover = it.getStringExtra("cover");
        creator = it.getStringExtra("creator");
        local = it.getBooleanExtra("local", false);

        coverView = (ImageView) findViewById(R.id.pl_cover);
        nameView = (TextView) findViewById(R.id.pl_name);
        metaView = (TextView) findViewById(R.id.pl_meta);
        barTitle = (TextView) findViewById(R.id.pl_bar_title);
        list = (ListView) findViewById(R.id.pl_list);
        state = (LinearLayout) findViewById(R.id.pl_state);
        progress = (ProgressBar) findViewById(R.id.pl_progress);
        status = (TextView) findViewById(R.id.pl_status);

        findViewById(R.id.pl_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        findViewById(R.id.pl_play).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (tracks.isEmpty()) {
                    Util.toast(PlaylistActivity.this, "Nothing to play yet");
                    return;
                }
                PlayerCtl.setShuffle(false);
                PlayerCtl.play(new ArrayList<>(tracks), 0);
                startActivity(new Intent(PlaylistActivity.this, PlayerActivity.class));
            }
        });

        findViewById(R.id.pl_shuffle).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (tracks.isEmpty()) {
                    Util.toast(PlaylistActivity.this, "Nothing to play yet");
                    return;
                }
                PlayerCtl.setShuffle(true);
                PlayerCtl.play(new ArrayList<>(tracks), 0);
                startActivity(new Intent(PlaylistActivity.this, PlayerActivity.class));
            }
        });

        adapter = new TrackAdapter(this, tracks, new TrackAdapter.Callback() {
            @Override
            public void onTrackClick(Track track, int position) {
                PlayerCtl.play(new ArrayList<>(tracks), position);
                startActivity(new Intent(PlaylistActivity.this, PlayerActivity.class));
            }

            @Override
            public void onTrackMenu(Track track, int position, View anchor) {
                Menus.trackMenu(PlaylistActivity.this, track, new Runnable() {
                    @Override
                    public void run() {
                        adapter.notifyDataSetChanged();
                    }
                });
            }
        });
        list.setAdapter(adapter);

        nameView.setText(name == null ? "Playlist" : name);
        barTitle.setText(name == null ? "Playlist" : name);
        metaView.setText(local ? "" : "Loading\u2026");

        if (local) {
            loadLocal();
        } else if (id == null || id.isEmpty()) {
            showState(false, "This playlist link is missing its id.");
        } else {
            loadRemote();
        }
    }

    private void loadLocal() {
        tracks.clear();
        tracks.addAll(Store.playlistTracks(this, name));
        adapter.notifyDataSetChanged();
        metaView.setText(tracks.size() + (tracks.size() == 1 ? " song" : " songs"));
        coverView.setImageResource(R.drawable.ic_note);
        coverView.setPadding(Util.dp(this, 26), Util.dp(this, 26),
                Util.dp(this, 26), Util.dp(this, 26));
        if (tracks.isEmpty()) {
            showState(false, "This playlist is empty.\nAdd songs from any track's \u22EE menu.");
        } else {
            hideState();
        }
    }

    private void loadRemote() {
        if (cover != null && !cover.isEmpty()) {
            ImageLoader.loadUrl(coverView, cover, 300);
        }
        showState(true, "Loading playlist\u2026");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final Playlist p = Api.playlist(getApplicationContext(), id);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            tracks.clear();
                            tracks.addAll(p.tracks);
                            adapter.notifyDataSetChanged();
                            if (p.name != null && !p.name.isEmpty() && !"Playlist".equals(p.name)) {
                                nameView.setText(p.name);
                                barTitle.setText(p.name);
                            }
                            String meta = p.creator == null ? "" : p.creator;
                            if (p.tracks.size() > 0) {
                                meta = meta.isEmpty() ? p.tracks.size() + " songs"
                                        : meta + " · " + p.tracks.size() + " songs";
                            }
                            metaView.setText(meta);
                            if (p.cover != null && !p.cover.isEmpty()) {
                                ImageLoader.loadUrl(coverView, p.cover, 300);
                            } else if (!tracks.isEmpty()) {
                                ImageLoader.loadTrack(coverView, tracks.get(0), 300);
                            } else if (!tracks.isEmpty()) {
                                ImageLoader.loadTrack(coverView, tracks.get(0), 300);
                            }
                            if (tracks.isEmpty()) {
                                showState(false, "This playlist has no playable songs.");
                            } else {
                                hideState();
                            }
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            metaView.setText("");
                            showState(false, e.getMessage() == null
                                    ? "Couldn't load this playlist." : e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private void showState(boolean loading, String message) {
        state.setVisibility(View.VISIBLE);
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        status.setText(message);
    }

    private void hideState() {
        state.setVisibility(View.GONE);
    }
}
