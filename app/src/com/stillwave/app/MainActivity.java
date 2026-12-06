package com.stillwave.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

public class MainActivity extends Activity {

    private FrameLayout content;
    private LinearLayout navSearch, navDiscover, navLibrary, navSettings;
    private ImageView navSearchIcon, navDiscoverIcon, navLibraryIcon, navSettingsIcon;
    private TextView navSearchLabel, navDiscoverLabel, navLibraryLabel, navSettingsLabel;

    private View miniRoot;
    private ImageView miniCover, miniPlay, miniNext;
    private TextView miniTitle, miniArtist;
    private ProgressBar miniProgress;

    private SearchSection search;
    private DiscoverSection discover;
    private LibrarySection library;
    private SettingsSection settings;

    private int section = -1;
    private String lastCoverKey = null;

    private final PlayerCtl.Listener listener = new PlayerCtl.Listener() {
        @Override
        public void onPlayerState() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    updateMini();
                }
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        PlayerCtl.init(getApplicationContext());
        ImageLoader.init(getApplicationContext());
        WebApi.start(getApplicationContext());
        WebApi.start(getApplicationContext());

        setContentView(R.layout.activity_main);
        content = (FrameLayout) findViewById(R.id.content);

        navSearch = (LinearLayout) findViewById(R.id.nav_search);
        navDiscover = (LinearLayout) findViewById(R.id.nav_discover);
        navLibrary = (LinearLayout) findViewById(R.id.nav_library);
        navSettings = (LinearLayout) findViewById(R.id.nav_settings);
        navSearchIcon = (ImageView) findViewById(R.id.nav_search_icon);
        navDiscoverIcon = (ImageView) findViewById(R.id.nav_discover_icon);
        navLibraryIcon = (ImageView) findViewById(R.id.nav_library_icon);
        navSettingsIcon = (ImageView) findViewById(R.id.nav_settings_icon);
        navSearchLabel = (TextView) findViewById(R.id.nav_search_label);
        navDiscoverLabel = (TextView) findViewById(R.id.nav_discover_label);
        navLibraryLabel = (TextView) findViewById(R.id.nav_library_label);
        navSettingsLabel = (TextView) findViewById(R.id.nav_settings_label);

        navSearch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSection(0);
            }
        });
        navDiscover.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSection(1);
            }
        });
        navLibrary.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSection(2);
            }
        });
        navSettings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSection(3);
            }
        });

        miniRoot = findViewById(R.id.mini_root);
        miniCover = (ImageView) findViewById(R.id.mini_cover);
        miniPlay = (ImageView) findViewById(R.id.mini_play);
        miniNext = (ImageView) findViewById(R.id.mini_next);
        miniTitle = (TextView) findViewById(R.id.mini_title);
        miniArtist = (TextView) findViewById(R.id.mini_artist);
        miniProgress = (ProgressBar) findViewById(R.id.mini_progress);

        findViewById(R.id.mini_body).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, PlayerActivity.class));
            }
        });
        miniPlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PlayerCtl.toggle();
            }
        });
        miniNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PlayerCtl.next(false);
            }
        });

        showSection(0);
        updateMini();
        askNotificationPermission();
    }

    @Override
    protected void onResume() {
        super.onResume();
        PlayerCtl.addListener(listener);
        updateMini();
        if (library != null && section == 2) library.refresh();
    }

    @Override
    protected void onPause() {
        PlayerCtl.removeListener(listener);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (section != 0) {
            showSection(0);
        } else {
            super.onBackPressed();
        }
    }

    public SearchSection searchSection() {
        if (search == null) search = new SearchSection(this);
        return search;
    }

    public LibrarySection librarySection() {
        if (library == null) library = new LibrarySection(this);
        return library;
    }

    public void showSection(int idx) {
        if (section == idx) return;
        section = idx;
        content.removeAllViews();
        View v;
        switch (idx) {
            case 0:
                v = searchSection().view();
                searchSection().onShow();
                break;
            case 1:
                if (discover == null) discover = new DiscoverSection(this);
                v = discover.view();
                discover.onShow();
                break;
            case 2:
                v = librarySection().view();
                librarySection().onShow();
                break;
            default:
                if (settings == null) settings = new SettingsSection(this);
                v = settings.view();
                settings.onShow();
                break;
        }
        content.addView(v, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        updateNav();
    }

    private void updateNav() {
        int on = 0xFF9079FB;
        int off = 0xFF9A93B0;
        navSearchIcon.setColorFilter(section == 0 ? on : off);
        navDiscoverIcon.setColorFilter(section == 1 ? on : off);
        navLibraryIcon.setColorFilter(section == 2 ? on : off);
        navSettingsIcon.setColorFilter(section == 3 ? on : off);
        navSearchLabel.setTextColor(section == 0 ? on : off);
        navDiscoverLabel.setTextColor(section == 1 ? on : off);
        navLibraryLabel.setTextColor(section == 2 ? on : off);
        navSettingsLabel.setTextColor(section == 3 ? on : off);
    }

    private void updateMini() {
        Track t = PlayerCtl.current();
        if (t == null) {
            miniRoot.setVisibility(View.GONE);
            return;
        }
        miniRoot.setVisibility(View.VISIBLE);
        miniTitle.setText(t.name);
        miniArtist.setText(t.subtitle());
        miniPlay.setImageResource(PlayerCtl.playing ? R.drawable.ic_pause : R.drawable.ic_play);

        int dur = PlayerCtl.durationMs;
        int pos = PlayerCtl.positionMs;
        miniProgress.setProgress(dur > 0 ? (int) Math.min(1000, (long) pos * 1000 / dur) : 0);

        if (!t.key().equals(lastCoverKey)) {
            lastCoverKey = t.key();
            ImageLoader.loadTrack(miniCover, t, 120);
        }
    }

    private void askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 42);
            }
        }
    }
}
