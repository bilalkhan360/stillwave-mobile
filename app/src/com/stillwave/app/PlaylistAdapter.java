package com.stillwave.app;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;

public class PlaylistAdapter extends BaseAdapter {

    public interface Callback {
        void onPlaylistClick(Playlist playlist);

        void onPlaylistMenu(Playlist playlist, View anchor);
    }

    private final Context ctx;
    private final List<Playlist> items;
    private final Callback cb;

    public PlaylistAdapter(Context ctx, List<Playlist> items, Callback cb) {
        this.ctx = ctx;
        this.items = items;
        this.cb = cb;
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Playlist getItem(int position) {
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
            v = LayoutInflater.from(ctx).inflate(R.layout.item_playlist, parent, false);
        }
        final Playlist p = items.get(position);
        TextView name = (TextView) v.findViewById(R.id.ip_name);
        TextView meta = (TextView) v.findViewById(R.id.ip_meta);
        ImageView cover = (ImageView) v.findViewById(R.id.ip_cover);
        ImageView more = (ImageView) v.findViewById(R.id.ip_more);

        name.setText(p.name);
        meta.setText(p.meta());
        if (p.cover != null && !p.cover.isEmpty()) {
            ImageLoader.loadUrl(cover, p.cover, 240);
        } else {
            cover.setImageResource(R.drawable.ic_note);
            cover.setPadding(16, 16, 16, 16);
        }

        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (cb != null) cb.onPlaylistClick(p);
            }
        });
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (cb != null) cb.onPlaylistMenu(p, view);
            }
        });
        return v;
    }
}
