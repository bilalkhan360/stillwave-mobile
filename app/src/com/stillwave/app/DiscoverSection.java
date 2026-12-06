package com.stillwave.app;

import android.app.Activity;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

public class DiscoverSection {

    private static final String[][] CHARTS = {
            {"3778678", "Hot Songs", "NetEase hot chart · refreshed daily"},
            {"3779629", "New Releases", "NetEase new releases chart"},
            {"19723756", "Soaring", "NetEase viral chart"},
            {"2884035", "Originals", "NetEase original chart"}
    };

    private final MainActivity main;
    private final Activity act;
    private final View root;
    private final LinearLayout cards;
    private final LinearLayout actions;

    public DiscoverSection(MainActivity main) {
        this.main = main;
        this.act = main;
        root = LayoutInflater.from(act).inflate(R.layout.view_discover, null);
        cards = (LinearLayout) root.findViewById(R.id.chart_cards);
        actions = (LinearLayout) root.findViewById(R.id.discover_actions);

        for (String[] chart : CHARTS) {
            final String id = chart[0];
            final String title = chart[1];
            addCard(cards, R.drawable.ic_equalizer, chart[1], chart[2], new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent i = new Intent(act, PlaylistActivity.class);
                    i.putExtra("id", id);
                    i.putExtra("name", title);
                    act.startActivity(i);
                }
            });
        }

        addCard(actions, R.drawable.ic_search, "Search playlists",
                "Millions of curated NetEase playlists", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        main.showSection(0);
                        main.searchSection().focusPlaylists();
                    }
                });

        addCard(actions, R.drawable.ic_shuffle, "Shuffle favourites",
                "Play everything you've hearted", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        List<Track> favs = Store.favorites(act);
                        if (favs.isEmpty()) {
                            Util.toast(act, "No favourites yet");
                            return;
                        }
                        PlayerCtl.setShuffle(true);
                        PlayerCtl.play(favs, 0);
                        act.startActivity(new Intent(act, PlayerActivity.class));
                    }
                });

        addCard(actions, R.drawable.ic_download, "Downloads",
                "Play your saved music offline", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        main.showSection(2);
                        main.librarySection().setTab(2);
                    }
                });
    }

    private void addCard(LinearLayout parent, int icon, String title, String sub,
                         View.OnClickListener click) {
        View card = LayoutInflater.from(act).inflate(R.layout.item_playlist_card, parent, false);
        ((TextView) card.findViewById(R.id.pc_title)).setText(title);
        ((TextView) card.findViewById(R.id.pc_sub)).setText(sub);
        ((ImageView) card.findViewById(R.id.pc_icon)).setImageResource(icon);
        card.setOnClickListener(click);
        parent.addView(card);
    }

    public View view() {
        return root;
    }

    public void onShow() {
    }
}
