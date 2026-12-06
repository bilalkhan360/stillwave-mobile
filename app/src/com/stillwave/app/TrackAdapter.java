package com.stillwave.app;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;

public class TrackAdapter extends BaseAdapter {

    public interface Callback {
        void onTrackClick(Track track, int position);

        void onTrackMenu(Track track, int position, View anchor);
    }

    private final Context ctx;
    private final List<Track> items;
    private final Callback cb;
    private final boolean showMenu;

    public TrackAdapter(Context ctx, List<Track> items, Callback cb) {
        this(ctx, items, cb, true);
    }

    public TrackAdapter(Context ctx, List<Track> items, Callback cb, boolean showMenu) {
        this.ctx = ctx;
        this.items = items;
        this.cb = cb;
        this.showMenu = showMenu;
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Track getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(final int position, View convertView, ViewGroup parent) {
        View v = convertView;
        if (v == null) {
            v = LayoutInflater.from(ctx).inflate(R.layout.item_track, parent, false);
        }
        final Track t = items.get(position);
        TextView title = (TextView) v.findViewById(R.id.it_title);
        TextView artist = (TextView) v.findViewById(R.id.it_artist);
        TextView dur = (TextView) v.findViewById(R.id.it_dur);
        ImageView cover = (ImageView) v.findViewById(R.id.it_cover);
        ImageView now = (ImageView) v.findViewById(R.id.it_now);
        ImageView more = (ImageView) v.findViewById(R.id.it_more);

        title.setText(t.name);
        artist.setText(t.subtitle());
        dur.setText(t.duration > 0 ? Util.fmtTime(t.duration) : "");

        Track cur = PlayerCtl.current();
        boolean isCur = cur != null && cur.key().equals(t.key());
        title.setTextColor(isCur ? 0xFF9079FB : 0xFFF4F2FA);
        now.setVisibility(isCur && PlayerCtl.playing ? View.VISIBLE : View.GONE);

        ImageLoader.loadTrack(cover, t, 200);

        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (cb != null) cb.onTrackClick(t, position);
            }
        });

        if (showMenu) {
            more.setVisibility(View.VISIBLE);
            more.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (cb != null) cb.onTrackMenu(t, position, view);
                }
            });
        } else {
            more.setVisibility(View.GONE);
        }
        return v;
    }
}
