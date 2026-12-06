package com.stillwave.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/** Karaoke-style scrolling lyrics view. */
public class LrcView extends View {

    public interface OnSeekListener {
        void onSeek(int ms);
    }

    private final TextPaint pCur = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint pNorm = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint pTrans = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint pHint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    private Lrc lrc = new Lrc();
    private int current = -1;
    private float scroll = 0f;
    private float target = 0f;
    private int lineH;
    private float downY;
    private boolean dragging;
    private OnSeekListener seekListener;

    public LrcView(Context c) {
        super(c);
        init(c);
    }

    public LrcView(Context c, AttributeSet a) {
        super(c, a);
        init(c);
    }

    public LrcView(Context c, AttributeSet a, int s) {
        super(c, a, s);
        init(c);
    }

    private void init(Context c) {
        float d = c.getResources().getDisplayMetrics().scaledDensity;
        lineH = Math.round(46 * d);

        pCur.setColor(0xFF9079FB);
        pCur.setTextSize(19 * d);
        pCur.setTextAlign(Paint.Align.CENTER);
        pCur.setFakeBoldText(true);

        pNorm.setColor(0xFFB9B3CC);
        pNorm.setTextSize(15.5f * d);
        pNorm.setTextAlign(Paint.Align.CENTER);

        pTrans.setColor(0xFF857E99);
        pTrans.setTextSize(13 * d);
        pTrans.setTextAlign(Paint.Align.CENTER);

        pHint.setColor(0xFF6B6480);
        pHint.setTextSize(14 * d);
        pHint.setTextAlign(Paint.Align.CENTER);
    }

    public void setSeekListener(OnSeekListener l) {
        this.seekListener = l;
    }

    public void setLrc(Lrc l) {
        this.lrc = l == null ? new Lrc() : l;
        this.current = -1;
        this.scroll = 0;
        this.target = 0;
        invalidate();
    }

    public void clear() {
        setLrc(null);
    }

    public void setPosition(int ms) {
        if (lrc == null || lrc.lines.isEmpty()) return;
        int idx = lrc.indexAt(ms);
        if (idx != current) {
            current = idx;
            target = idx * lineH;
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;

        if (lrc == null || lrc.lines.isEmpty()) {
            canvas.drawText("No lyrics available", w / 2f, h / 2f, pHint);
            return;
        }

        // ease toward the target scroll offset
        float diff = target - scroll;
        if (Math.abs(diff) > 0.4f) {
            scroll += diff * 0.22f;
            postInvalidateOnAnimation();
        } else {
            scroll = target;
        }

        float centerY = h / 2f;
        for (int i = 0; i < lrc.lines.size(); i++) {
            float y = centerY + i * lineH - scroll;
            if (y < -lineH * 1.5f || y > h + lineH * 1.5f) continue;

            Lrc.Line line = lrc.lines.get(i);
            boolean isCur = i == current;
            float dist = Math.abs(i - (current < 0 ? 0 : current));
            int alpha = (int) Math.max(38, 255 - dist * 62);

            TextPaint paint = isCur ? pCur : pNorm;
            paint.setAlpha(isCur ? 255 : alpha);
            String text = fit(line.text, paint, w - 16);
            canvas.drawText(text, w / 2f, y, paint);

            if (isCur && line.trans != null && !line.trans.isEmpty()) {
                pTrans.setAlpha(200);
                String tr = fit(line.trans, pTrans, w - 16);
                canvas.drawText(tr, w / 2f, y + 24 * getResources().getDisplayMetrics().scaledDensity,
                        pTrans);
            }
        }
    }

    private String fit(String text, TextPaint paint, int maxWidth) {
        if (text == null) return "";
        if (paint.measureText(text) <= maxWidth) return text;
        int end = text.length();
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--;
        }
        return text.substring(0, Math.max(1, end)) + "…";
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downY = e.getY();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(e.getY() - downY) > 12) dragging = true;
                return true;
            case MotionEvent.ACTION_UP:
                if (!dragging && seekListener != null && lrc != null && !lrc.lines.isEmpty()) {
                    float centerY = getHeight() / 2f;
                    int idx = Math.round((e.getY() - centerY + scroll) / lineH);
                    if (idx >= 0 && idx < lrc.lines.size()) {
                        seekListener.onSeek(lrc.lines.get(idx).time);
                    }
                }
                return true;
        }
        return super.onTouchEvent(e);
    }
}
