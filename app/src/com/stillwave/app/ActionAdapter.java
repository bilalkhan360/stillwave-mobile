package com.stillwave.app;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;

/** Generic icon + title + subtitle row, used by settings and library. */
public class ActionAdapter extends BaseAdapter {

    public static class Row {
        public int icon;
        public String title = "";
        public String sub = "";
        public String value = "";
        public boolean chevron = true;
        public boolean menu = false;
        public Object tag;

        public Row(int icon, String title, String sub) {
            this.icon = icon;
            this.title = title;
            this.sub = sub;
        }
    }

    public interface Callback {
        void onRowClick(Row row, int position);

        void onRowMenu(Row row, int position, View anchor);
    }

    private final Context ctx;
    private final List<Row> items;
    private final Callback cb;

    public ActionAdapter(Context ctx, List<Row> items, Callback cb) {
        this.ctx = ctx;
        this.items = items;
        this.cb = cb;
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Row getItem(int position) {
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
            v = LayoutInflater.from(ctx).inflate(R.layout.item_action, parent, false);
        }
        final Row r = items.get(position);
        ImageView icon = (ImageView) v.findViewById(R.id.ia_icon);
        TextView title = (TextView) v.findViewById(R.id.ia_title);
        TextView sub = (TextView) v.findViewById(R.id.ia_sub);
        TextView value = (TextView) v.findViewById(R.id.ia_value);
        ImageView more = (ImageView) v.findViewById(R.id.ia_more);
        ImageView chevron = (ImageView) v.findViewById(R.id.ia_chevron);

        icon.setImageResource(r.icon);
        title.setText(r.title);
        if (r.sub == null || r.sub.isEmpty()) {
            sub.setVisibility(View.GONE);
        } else {
            sub.setVisibility(View.VISIBLE);
            sub.setText(r.sub);
        }
        if (r.value == null || r.value.isEmpty()) {
            value.setVisibility(View.GONE);
        } else {
            value.setVisibility(View.VISIBLE);
            value.setText(r.value);
        }
        chevron.setVisibility(r.chevron ? View.VISIBLE : View.GONE);
        more.setVisibility(r.menu ? View.VISIBLE : View.GONE);

        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (cb != null) cb.onRowClick(r, position);
            }
        });
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (cb != null) cb.onRowMenu(r, position, view);
            }
        });
        return v;
    }
}
