package com.example.truparkingapp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Decorative remaining-time ring; the adjacent TextView provides accessible time text. */
public class CountdownRingView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final float strokeWidth;
    private float fraction;

    public CountdownRingView(Context context, AttributeSet attrs) {
        super(context, attrs);
        strokeWidth = 4f * getResources().getDisplayMetrics().density;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeWidth);
        paint.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setRemaining(long remainingMillis, long totalMillis) {
        fraction = totalMillis > 0
                ? (float) Math.max(0d, Math.min(1d, (double) remainingMillis / totalMillis))
                : 0f;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float radius = Math.max(0f, (Math.min(getWidth(), getHeight()) - strokeWidth) / 2f);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        bounds.set(cx - radius, cy - radius, cx + radius, cy + radius);
        paint.setColor(getContext().getColor(R.color.pme_blue_light));
        canvas.drawOval(bounds, paint);
        if (fraction > 0f) {
            paint.setColor(getContext().getColor(R.color.pme_blue));
            canvas.drawArc(bounds, -90f, 360f * fraction, false, paint);
        }
    }
}
