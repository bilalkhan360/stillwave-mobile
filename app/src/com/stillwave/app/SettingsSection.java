package com.stillwave.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

public class SettingsSection {

    private final Activity act;
    private final View root;
    private final LinearLayout container;

    public SettingsSection(Activity act) {
        this.act = act;
        root = LayoutInflater.from(act).inflate(R.layout.view_settings, null);
        container = (LinearLayout) root.findViewById(R.id.settings_container);
        build();
    }

    public View view() {
        return root;
    }

    public void onShow() {
    }

    /** Reads the real versionName so the About row never goes stale. */
    private String version() {
        try {
            return act.getPackageManager()
                    .getPackageInfo(act.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.0.1";
        }
    }

    private void build() {
        container.removeAllViews();

        TextView title = new TextView(act);
        title.setText("Settings");
        title.setTextColor(0xFFF4F2FA);
        title.setTextSize(26);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        container.addView(title);

        header("Playback");
        row(R.drawable.ic_note, "Music source", Api.labelFor(Store.source(act)), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickSource();
            }
        });
        row(R.drawable.ic_equalizer, "Streaming quality", qualityLabel(Store.bitrate(act)), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickQuality();
            }
        });

        header("Network");
        row(R.drawable.ic_refresh, "API server", hostLabel(Store.host(act)), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickHost();
            }
        });

        header("Storage");
        row(R.drawable.ic_trash, "Clear image cache", "", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Menus.confirm(act, "Clear image cache", "Remove cached artwork? It will download again.",
                        new Runnable() {
                            @Override
                            public void run() {
                                ImageLoader.clearCache();
                                Util.toast(act, "Image cache cleared");
                            }
                        });
            }
        });
        row(R.drawable.ic_history, "Clear play history", "", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Menus.confirm(act, "Clear history", "Remove all recently played songs?",
                        new Runnable() {
                            @Override
                            public void run() {
                                Store.clearHistory(act);
                                Util.toast(act, "History cleared");
                            }
                        });
            }
        });

        header("About");
        row(R.drawable.ic_note, "Stillwave", "Version " + version(), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                about();
            }
        });

        TextView footer = new TextView(act);
        footer.setText("Music is streamed from public third-party APIs and belongs to its "
                + "respective owners. This app is an unofficial client.");
        footer.setTextColor(0xFF6B6480);
        footer.setTextSize(11);
        footer.setLineSpacing(Util.dp(act, 3), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Util.dp(act, 22);
        container.addView(footer, lp);
    }

    private void header(String text) {
        TextView tv = new TextView(act);
        tv.setText(text.toUpperCase());
        tv.setTextColor(0xFF6B6480);
        tv.setTextSize(11);
        tv.setLetterSpacing(0.12f);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Util.dp(act, 22);
        lp.bottomMargin = Util.dp(act, 6);
        container.addView(tv, lp);
    }

    private void row(int icon, String title, String value, View.OnClickListener click) {
        View v = LayoutInflater.from(act).inflate(R.layout.item_action, container, false);
        ((ImageView) v.findViewById(R.id.ia_icon)).setImageResource(icon);
        ((TextView) v.findViewById(R.id.ia_title)).setText(title);
        TextView sub = (TextView) v.findViewById(R.id.ia_sub);
        sub.setVisibility(View.GONE);
        TextView val = (TextView) v.findViewById(R.id.ia_value);
        if (value != null && !value.isEmpty()) {
            val.setText(value);
            val.setVisibility(View.VISIBLE);
        } else {
            val.setVisibility(View.GONE);
        }
        v.findViewById(R.id.ia_more).setVisibility(View.GONE);
        v.setOnClickListener(click);
        container.addView(v);

        View divider = new View(act);
        divider.setBackgroundColor(0xFF2A2340);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = Util.dp(act, 50);
        container.addView(divider, lp);
    }

    private String qualityLabel(int br) {
        if (br >= 999) return "Lossless";
        if (br >= 320) return "320 kbps";
        return "128 kbps";
    }

    private String hostLabel(String host) {
        if (host.contains("-cn.")) return "China mirror";
        if (host.contains("-hk.")) return "Hong Kong mirror";
        if (host.contains("-us.")) return "US mirror";
        return "Global";
    }

    private void pickSource() {
        final String[] ids = Api.SOURCE_IDS;
        String[] labels = Api.SOURCE_LABELS;
        int current = 0;
        for (int i = 0; i < ids.length; i++) if (ids[i].equals(Store.source(act))) current = i;
        new AlertDialog.Builder(act, R.style.Dialog)
                .setTitle("Music source")
                .setSingleChoiceItems(labels, current, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Store.setSource(act, ids[which]);
                        d.dismiss();
                        build();
                    }
                })
                .show();
    }

    private void pickQuality() {
        final int[] values = {128, 320, 999};
        String[] labels = {"128 kbps · saves data", "320 kbps · recommended", "Lossless · where available"};
        int current = 0;
        int br = Store.bitrate(act);
        for (int i = 0; i < values.length; i++) if (values[i] == br) current = i;
        new AlertDialog.Builder(act, R.style.Dialog)
                .setTitle("Streaming quality")
                .setSingleChoiceItems(labels, current, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Store.setBitrate(act, values[which]);
                        d.dismiss();
                        build();
                    }
                })
                .show();
    }

    private void pickHost() {
        String[] labels = {"Global · music-api.gdstudio.xyz", "China mirror · -cn",
                "Hong Kong mirror · -hk", "US mirror · -us"};
        int current = 0;
        String host = Store.host(act);
        for (int i = 0; i < Api.HOSTS.length; i++) if (Api.HOSTS[i].equals(host)) current = i;
        new AlertDialog.Builder(act, R.style.Dialog)
                .setTitle("API server")
                .setSingleChoiceItems(labels, current, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Store.setHost(act, Api.HOSTS[which]);
                        d.dismiss();
                        build();
                    }
                })
                .show();
    }

    private void about() {
        String msg = "Stillwave " + version() + "\n\n"
                + "A native Android player for the GD Studio music catalogue. Search across "
                + "seven music sources, stream in up to lossless quality, follow lyrics, and "
                + "keep favourites, playlists and downloads on your device.\n\n"
                + "Music is provided by public third-party services and belongs to its "
                + "respective owners. Please support the artists you love.\n\n"
                + "Unofficial client \u00b7 not affiliated with GD Studio.";
        new AlertDialog.Builder(act, R.style.Dialog)
                .setTitle("About")
                .setMessage(msg)
                .setPositiveButton("Close", null)
                .show();
    }
}
