package com.stillwave.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Shared dialogs: track menus, playlist pickers, text prompts. */
public final class Menus {

    private Menus() {
    }

    public interface OnText {
        void onText(String value);
    }

    public static void trackMenu(final Activity a, final Track t, final Runnable refresh) {
        if (a == null || t == null) return;
        final List<String> opts = new ArrayList<>();
        opts.add("Play next");
        opts.add("Add to queue");
        opts.add("Add to playlist");
        opts.add(Store.isFavorite(a, t) ? "Remove from favourites" : "Add to favourites");
        opts.add(Store.isDownloaded(a, t) ? "Remove download" : "Download");
        opts.add("Song info");

        new AlertDialog.Builder(a, R.style.Dialog)
                .setTitle(t.name)
                .setItems(opts.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0:
                                PlayerCtl.addNext(t);
                                Util.toast(a, "Playing next");
                                break;
                            case 1:
                                PlayerCtl.enqueue(t);
                                Util.toast(a, "Added to queue");
                                break;
                            case 2:
                                pickPlaylist(a, t);
                                break;
                            case 3:
                                boolean fav = Store.toggleFavorite(a, t);
                                Util.toast(a, fav ? "Added to favourites" : "Removed from favourites");
                                if (refresh != null) refresh.run();
                                break;
                            case 4:
                                if (Store.isDownloaded(a, t)) {
                                    Store.removeDownload(a, t);
                                    Util.toast(a, "Download removed");
                                    if (refresh != null) refresh.run();
                                } else {
                                    Downloader.download(a, t, new Downloader.Callback() {
                                        @Override
                                        public void onFinished(Track track, boolean ok) {
                                            if (refresh != null) refresh.run();
                                        }
                                    });
                                    Util.toast(a, "Download started");
                                }
                                break;
                            case 5:
                                songInfo(a, t);
                                break;
                        }
                    }
                })
                .show();
    }

    public static void songInfo(Activity a, Track t) {
        String msg = "Title: " + t.name
                + "\n\nArtist: " + (t.artist.isEmpty() ? "—" : t.artist)
                + "\n\nAlbum: " + (t.album.isEmpty() ? "—" : t.album)
                + "\n\nSource: " + Api.labelFor(t.source)
                + "\n\nTrack ID: " + t.id
                + (t.duration > 0 ? "\n\nLength: " + Util.fmtTime(t.duration) : "")
                + qualityLine(t);
        new AlertDialog.Builder(a, R.style.Dialog)
                .setTitle("Song info")
                .setMessage(msg)
                .setPositiveButton("Close", null)
                .show();
    }


    /** Only meaningful for the track that is actually loaded. */
    private static String qualityLine(Track t) {
        Track cur = PlayerCtl.current();
        if (cur == null || !cur.key().equals(t.key())) return "";
        if (PlayerCtl.quality == null || PlayerCtl.quality.isEmpty()) return "";
        return "\n\nQuality: " + PlayerCtl.quality;
    }

    public static void pickPlaylist(final Activity a, final Track t) {
        final List<String> names = Store.playlistNames(a);
        final List<String> opts = new ArrayList<>(names);
        opts.add("＋ New playlist…");
        new AlertDialog.Builder(a, R.style.Dialog)
                .setTitle("Add to playlist")
                .setItems(opts.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == names.size()) {
                            prompt(a, "New playlist", "", new OnText() {
                                @Override
                                public void onText(String value) {
                                    if (value == null || value.trim().isEmpty()) return;
                                    Store.createPlaylist(a, value.trim());
                                    Store.addToPlaylist(a, value.trim(), t);
                                    Util.toast(a, "Added to " + value.trim());
                                }
                            });
                        } else {
                            Store.addToPlaylist(a, names.get(which), t);
                            Util.toast(a, "Added to " + names.get(which));
                        }
                    }
                })
                .show();
    }

    public static void prompt(Activity a, String title, String initial, final OnText cb) {
        final EditText input = new EditText(a);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(initial);
        input.setTextColor(0xFFF4F2FA);
        input.setHintTextColor(0xFF6B6480);
        input.setSingleLine(true);
        int vp = Util.dp(a, 10);
        input.setPadding(0, vp, 0, vp);
        int pad = Util.dp(a, 20);
        FrameLayout wrap = new FrameLayout(a);
        wrap.setPadding(pad, Util.dp(a, 8), pad, 0);
        wrap.addView(input, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(a, R.style.Dialog)
                .setTitle(title)
                .setView(wrap)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (cb != null) cb.onText(input.getText().toString());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    public static void confirm(Activity a, String title, String message, final Runnable yes) {
        new AlertDialog.Builder(a, R.style.Dialog)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (yes != null) yes.run();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    public static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_SHORT).show();
    }

    public static View anchor(Activity a) {
        return a.getWindow().getDecorView();
    }
}
