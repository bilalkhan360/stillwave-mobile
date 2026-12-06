package com.stillwave.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class SearchSection {

    private final Activity act;
    private final View root;
    private final EditText input;
    private final LinearLayout chips;
    private final ListView list;
    private final LinearLayout state;
    private final ProgressBar progress;
    private final TextView status;
    private final TextView count;
    private final TextView modeSongs;
    private final TextView modePlaylists;
    private final ImageView stateIcon;

    private String source;
    private int mode = 0;             // 0 songs, 1 playlists
    private int page = 1;
    private boolean loading = false;
    private boolean more = true;

    private final List<Track> tracks = new ArrayList<>();
    private final List<Playlist> playlists = new ArrayList<>();
    private TrackAdapter trackAdapter;
    private PlaylistAdapter playlistAdapter;

    public SearchSection(Activity act) {
        this.act = act;
        this.source = Store.source(act);
        root = LayoutInflater.from(act).inflate(R.layout.view_search, null);
        input = (EditText) root.findViewById(R.id.search_input);
        chips = (LinearLayout) root.findViewById(R.id.source_chips);
        list = (ListView) root.findViewById(R.id.search_list);
        state = (LinearLayout) root.findViewById(R.id.search_state);
        progress = (ProgressBar) root.findViewById(R.id.search_progress);
        status = (TextView) root.findViewById(R.id.search_status);
        count = (TextView) root.findViewById(R.id.search_count);
        modeSongs = (TextView) root.findViewById(R.id.mode_songs);
        modePlaylists = (TextView) root.findViewById(R.id.mode_playlists);
        stateIcon = (ImageView) root.findViewById(R.id.search_state_icon);
        ((TextView) root.findViewById(R.id.search_sub)).setText(
                Api.SOURCE_IDS.length + " music sources \u00b7 one search box");

        trackAdapter = new TrackAdapter(act, tracks, new TrackAdapter.Callback() {
            @Override
            public void onTrackClick(Track track, int position) {
                PlayerCtl.play(tracks, position);
            }

            @Override
            public void onTrackMenu(Track track, int position, View anchor) {
                Menus.trackMenu(act, track, null);
            }
        });

        playlistAdapter = new PlaylistAdapter(act, playlists, new PlaylistAdapter.Callback() {
            @Override
            public void onPlaylistClick(Playlist playlist) {
                openPlaylist(playlist);
            }

            @Override
            public void onPlaylistMenu(Playlist playlist, View anchor) {
                openPlaylist(playlist);
            }
        });

        list.setAdapter(trackAdapter);
        buildChips();

        View.OnClickListener searchClick = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideKeyboard();
                doSearch(false);
            }
        };
        root.findViewById(R.id.search_btn).setOnClickListener(searchClick);

        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER)) {
                    hideKeyboard();
                    doSearch(false);
                    return true;
                }
                return false;
            }
        });

        modeSongs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mode == 0) return;
                mode = 0;
                styleMode();
                if (!tracks.isEmpty() || !playlists.isEmpty()) doSearch(false);
            }
        });

        modePlaylists.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mode == 1) return;
                mode = 1;
                styleMode();
                if (!tracks.isEmpty() || !playlists.isEmpty()) doSearch(false);
            }
        });

        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            @Override
            public void onScroll(AbsListView view, int first, int visible, int total) {
                if (more && !loading && total > 0 && first + visible >= total - 2) {
                    doSearch(true);
                }
            }
        });

        showHint();
    }

    public View view() {
        return root;
    }

    public void onShow() {
    }

    /** Called from Discover when the user wants to browse playlists. */
    public void focusPlaylists() {
        mode = 1;
        styleMode();
        input.requestFocus();
        input.postDelayed(new Runnable() {
            @Override
            public void run() {
                InputMethodManager imm =
                        (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 200);
    }

    private void styleMode() {
        modeSongs.setBackgroundResource(mode == 0 ? R.drawable.bg_pill_sel : R.drawable.bg_pill);
        modeSongs.setTextColor(mode == 0 ? 0xFF0B0916 : 0xFF9A93B0);
        modeSongs.setTypeface(null, mode == 0 ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        modePlaylists.setBackgroundResource(mode == 1 ? R.drawable.bg_pill_sel : R.drawable.bg_pill);
        modePlaylists.setTextColor(mode == 1 ? 0xFF0B0916 : 0xFF9A93B0);
        modePlaylists.setTypeface(null, mode == 1 ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    private void buildChips() {
        chips.removeAllViews();
        for (int i = 0; i < Api.SOURCE_IDS.length; i++) {
            final String id = Api.SOURCE_IDS[i];
            TextView tv = new TextView(act);
            tv.setText(Api.SOURCE_LABELS[i]);
            tv.setTextSize(12);
            tv.setSingleLine(true);
            int ph = Util.dp(act, 14);
            int pv = Util.dp(act, 7);
            tv.setPadding(ph, pv, ph, pv);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Util.dp(act, 8));
            tv.setLayoutParams(lp);
            tv.setTag(id);
            tv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    source = id;
                    Store.setSource(act, id);
                    styleChips();
                    if (!input.getText().toString().trim().isEmpty()) doSearch(false);
                }
            });
            chips.addView(tv);
        }
        styleChips();
    }

    private void styleChips() {
        for (int i = 0; i < chips.getChildCount(); i++) {
            TextView tv = (TextView) chips.getChildAt(i);
            boolean sel = source.equals(tv.getTag());
            tv.setBackgroundResource(sel ? R.drawable.bg_pill_sel : R.drawable.bg_pill);
            tv.setTextColor(sel ? 0xFF0B0916 : 0xFF9A93B0);
            tv.setTypeface(null, sel ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm =
                    (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        } catch (Exception ignored) {
        }
    }

    private void doSearch(final boolean append) {
        if (loading) return;
        final String kw = input.getText().toString().trim();
        if (kw.isEmpty()) {
            Util.toast(act, "Type a song, artist or album first");
            return;
        }
        if (!append) {
            page = 1;
            tracks.clear();
            playlists.clear();
            more = true;
            trackAdapter.notifyDataSetChanged();
            playlistAdapter.notifyDataSetChanged();
            count.setText("");
            list.setAdapter(mode == 0 ? trackAdapter : playlistAdapter);
            showLoading();
        }
        loading = true;
        final int p = page;
        final int m = mode;
        final String src = source;

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (m == 0) {
                        final List<Track> res = Api.search(act.getApplicationContext(), kw, src, p, 20);
                        act.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                loading = false;
                                tracks.addAll(res);
                                more = res.size() >= 20;
                                page = p + 1;
                                trackAdapter.notifyDataSetChanged();
                                count.setText(tracks.size() + (tracks.size() == 1 ? " song" : " songs"));
                                if (tracks.isEmpty()) {
                                    showEmpty("Nothing found for \u201c" + kw + "\u201d.\nTry another source or spelling.");
                                } else {
                                    hideState();
                                }
                            }
                        });
                    } else {
                        final List<Playlist> res = Api.searchPlaylists(act.getApplicationContext(), kw, p, 20);
                        act.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                loading = false;
                                playlists.addAll(res);
                                more = res.size() >= 20;
                                page = p + 1;
                                playlistAdapter.notifyDataSetChanged();
                                count.setText(playlists.size()
                                        + (playlists.size() == 1 ? " playlist" : " playlists"));
                                if (playlists.isEmpty()) {
                                    showEmpty("No playlists found for \u201c" + kw + "\u201d.");
                                } else {
                                    hideState();
                                }
                            }
                        });
                    }
                } catch (final Exception e) {
                    act.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            String msg = e.getMessage() == null ? "Something went wrong." : e.getMessage();
                            if ((m == 0 && tracks.isEmpty()) || (m == 1 && playlists.isEmpty())) {
                                showError(msg);
                            } else {
                                Util.toast(act, msg);
                            }
                        }
                    });
                }
            }
        }).start();
    }

    private void showHint() {
        state.setVisibility(View.VISIBLE);
        progress.setVisibility(View.GONE);
        stateIcon.setVisibility(View.VISIBLE);
        stateIcon.setImageResource(R.drawable.ic_search);
        status.setText("Search across NetEase, Migu, YouTube Music, Tidal, Spotify, "
                + "Qobuz and Ximalaya.\n\nPick a source above, then hit search.");
    }

    private void showLoading() {
        state.setVisibility(View.VISIBLE);
        progress.setVisibility(View.VISIBLE);
        stateIcon.setVisibility(View.GONE);
        status.setText("Searching\u2026");
    }

    private void showEmpty(String msg) {
        state.setVisibility(View.VISIBLE);
        progress.setVisibility(View.GONE);
        stateIcon.setVisibility(View.VISIBLE);
        stateIcon.setImageResource(R.drawable.ic_note);
        status.setText(msg);
    }

    private void showError(String msg) {
        state.setVisibility(View.VISIBLE);
        progress.setVisibility(View.GONE);
        stateIcon.setVisibility(View.VISIBLE);
        stateIcon.setImageResource(R.drawable.ic_warning);
        status.setText(msg);
    }

    private void hideState() {
        state.setVisibility(View.GONE);
    }

    private void openPlaylist(Playlist p) {
        Intent i = new Intent(act, PlaylistActivity.class);
        i.putExtra("id", p.id);
        i.putExtra("name", p.name);
        i.putExtra("cover", p.cover);
        i.putExtra("creator", p.creator);
        act.startActivity(i);
    }
}
