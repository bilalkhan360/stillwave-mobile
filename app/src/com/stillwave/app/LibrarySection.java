package com.stillwave.app;

import android.app.Activity;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class LibrarySection {

    private final MainActivity main;
    private final Activity act;
    private final View root;
    private final ListView list;
    private final LinearLayout empty;
    private final ImageView emptyIcon;
    private final TextView emptyText;
    private final TextView[] tabs = new TextView[4];

    private int tab = 0;
    private final List<Track> trackItems = new ArrayList<>();
    private final List<Playlist> playlistItems = new ArrayList<>();

    private TrackAdapter trackAdapter;
    private PlaylistAdapter playlistAdapter;

    public LibrarySection(MainActivity main) {
        this.main = main;
        this.act = main;
        root = LayoutInflater.from(act).inflate(R.layout.view_library, null);
        list = (ListView) root.findViewById(R.id.lib_list);
        empty = (LinearLayout) root.findViewById(R.id.lib_empty);
        emptyIcon = (ImageView) root.findViewById(R.id.lib_empty_icon);
        emptyText = (TextView) root.findViewById(R.id.lib_empty_text);

        tabs[0] = (TextView) root.findViewById(R.id.lib_tab_0);
        tabs[1] = (TextView) root.findViewById(R.id.lib_tab_1);
        tabs[2] = (TextView) root.findViewById(R.id.lib_tab_2);
        tabs[3] = (TextView) root.findViewById(R.id.lib_tab_3);
        for (int i = 0; i < tabs.length; i++) {
            final int idx = i;
            tabs[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    setTab(idx);
                }
            });
        }

        trackAdapter = new TrackAdapter(act, trackItems, new TrackAdapter.Callback() {
            @Override
            public void onTrackClick(Track track, int position) {
                PlayerCtl.play(new ArrayList<>(trackItems), position);
                act.startActivity(new Intent(act, PlayerActivity.class));
            }

            @Override
            public void onTrackMenu(Track track, int position, View anchor) {
                if (tab == 2) {
                    Menus.confirm(act, "Remove download", "Delete \u201c" + track.name + "\u201d from this device?",
                            new Runnable() {
                                @Override
                                public void run() {
                                    Store.removeDownload(act, track);
                                    refresh();
                                }
                            });
                } else {
                    Menus.trackMenu(act, track, new Runnable() {
                        @Override
                        public void run() {
                            refresh();
                        }
                    });
                }
            }
        });

        playlistAdapter = new PlaylistAdapter(act, playlistItems, new PlaylistAdapter.Callback() {
            @Override
            public void onPlaylistClick(Playlist playlist) {
                openLocalPlaylist(playlist.name);
            }

            @Override
            public void onPlaylistMenu(Playlist playlist, View anchor) {
                playlistMenu(playlist.name);
            }
        });

        root.findViewById(R.id.lib_new).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Menus.prompt(act, "New playlist", "", new Menus.OnText() {
                    @Override
                    public void onText(String value) {
                        if (value == null || value.trim().isEmpty()) return;
                        if (Store.createPlaylist(act, value.trim())) {
                            setTab(1);
                            refresh();
                        } else {
                            Util.toast(act, "That playlist already exists");
                        }
                    }
                });
            }
        });

        refresh();
    }

    public View view() {
        return root;
    }

    public void onShow() {
        refresh();
    }

    public void setTab(int idx) {
        tab = Math.max(0, Math.min(3, idx));
        refresh();
    }

    public void refresh() {
        for (int i = 0; i < tabs.length; i++) {
            boolean sel = i == tab;
            tabs[i].setBackgroundResource(sel ? R.drawable.bg_pill_sel : R.drawable.bg_pill);
            tabs[i].setTextColor(sel ? 0xFF0B0916 : 0xFF9A93B0);
            tabs[i].setTypeface(null, sel ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }

        trackItems.clear();
        playlistItems.clear();

        String emptyMsg = "";
        int icon = R.drawable.ic_heart;

        switch (tab) {
            case 0:
                trackItems.addAll(Store.favorites(act));
                list.setAdapter(trackAdapter);
                emptyMsg = "No favourites yet.\nTap the \u2665 on any song to keep it here.";
                icon = R.drawable.ic_heart;
                break;
            case 1:
                for (String name : Store.playlistNames(act)) {
                    Playlist p = new Playlist();
                    p.name = name;
                    p.local = true;
                    p.tracks = Store.playlistTracks(act, name);
                    p.count = p.tracks.size();
                    playlistItems.add(p);
                }
                list.setAdapter(playlistAdapter);
                emptyMsg = "No playlists yet.\nTap + to create one.";
                icon = R.drawable.ic_library;
                break;
            case 2:
                trackItems.addAll(Store.downloads(act));
                list.setAdapter(trackAdapter);
                emptyMsg = "Nothing downloaded yet.\nUse the download button on any song.";
                icon = R.drawable.ic_download;
                break;
            default:
                trackItems.addAll(Store.history(act));
                list.setAdapter(trackAdapter);
                emptyMsg = "Your listening history will appear here.";
                icon = R.drawable.ic_history;
                break;
        }

        trackAdapter.notifyDataSetChanged();
        playlistAdapter.notifyDataSetChanged();

        boolean isEmpty = tab == 1 ? playlistItems.isEmpty() : trackItems.isEmpty();
        empty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        emptyIcon.setImageResource(icon);
        emptyText.setText(emptyMsg);
    }

    private void openLocalPlaylist(String name) {
        Intent i = new Intent(act, PlaylistActivity.class);
        i.putExtra("local", true);
        i.putExtra("name", name);
        act.startActivity(i);
    }

    private void playlistMenu(final String name) {
        String[] opts = {"Play", "Rename", "Delete"};
        new android.app.AlertDialog.Builder(act, R.style.Dialog)
                .setTitle(name)
                .setItems(opts, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        if (which == 0) {
                            List<Track> tracks = Store.playlistTracks(act, name);
                            if (tracks.isEmpty()) {
                                Util.toast(act, "This playlist is empty");
                                return;
                            }
                            PlayerCtl.play(tracks, 0);
                            act.startActivity(new Intent(act, PlayerActivity.class));
                        } else if (which == 1) {
                            Menus.prompt(act, "Rename playlist", name, new Menus.OnText() {
                                @Override
                                public void onText(String value) {
                                    Store.renamePlaylist(act, name, value);
                                    refresh();
                                }
                            });
                        } else {
                            Menus.confirm(act, "Delete playlist",
                                    "Delete \u201c" + name + "\u201d? This can't be undone.",
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            Store.deletePlaylist(act, name);
                                            refresh();
                                        }
                                    });
                        }
                    }
                })
                .show();
    }
}
