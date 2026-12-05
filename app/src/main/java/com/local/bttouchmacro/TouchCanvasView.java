package com.local.bttouchmacro;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

public class TouchCanvasView extends View {

    public interface OnCanvasTapListener {
        void onCanvasTapped(int xAbs, int yAbs);
    }

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotGreenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotOrangePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lastRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Bitmap bgBitmap;
    private List<MacroStep> steps = new ArrayList<>();
    private int lastXAbs = -1;
    private int lastYAbs = -1;
    private OnCanvasTapListener tapListener;

    public TouchCanvasView(Context context) {
        super(context);
        bgPaint.setColor(0xFF141C2B);

        gridPaint.setColor(0x33607D8B);
        gridPaint.setStrokeWidth(2f);

        borderPaint.setColor(0xFF00E676);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(4f);

        dotGreenPaint.setColor(0xCC00C853);
        dotOrangePaint.setColor(0xCCFF6D00);

        dotStrokePaint.setColor(Color.WHITE);
        dotStrokePaint.setStyle(Paint.Style.STROKE);
        dotStrokePaint.setStrokeWidth(3f);

        lastRingPaint.setColor(0xFFFFD54F);
        lastRingPaint.setStyle(Paint.Style.STROKE);
        lastRingPaint.setStrokeWidth(5f);

        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(32f);
        textPaint.setFakeBoldText(true);

        hintPaint.setColor(0xAA90A4AE);
        hintPaint.setTextAlign(Paint.Align.CENTER);
        hintPaint.setTextSize(30f);
    }

    public void setOnCanvasTapListener(OnCanvasTapListener listener) {
        this.tapListener = listener;
    }

    public void setScreenshot(Bitmap bmp) {
        this.bgBitmap = bmp;
        invalidate();
    }

    public void setSteps(List<MacroStep> list) {
        this.steps = (list != null) ? list : new ArrayList<>();
        invalidate();
    }

    public void setLastTap(int xAbs, int yAbs) {
        this.lastXAbs = xAbs;
        this.lastYAbs = yAbs;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxW = MeasureSpec.getSize(widthMeasureSpec);
        // Phone-like portrait box (~9:18 aspect ratio, capped cleanly so buttons below stay visible)
        float density = getResources().getDisplayMetrics().density;
        int desiredH = Math.min((int) (430 * density), (int) (maxW * 1.65f));
        int desiredW = Math.min(maxW, (int) (desiredH * 0.47f));
        if (desiredW < (int) (180 * density)) desiredW = Math.min(maxW, (int) (220 * density));
        setMeasuredDimension(desiredW, desiredH);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        RectF full = new RectF(0, 0, w, h);

        canvas.drawRect(full, bgPaint);

        if (bgBitmap != null && !bgBitmap.isRecycled()) {
            canvas.drawBitmap(bgBitmap, null, full, null);
        }

        // 10x10 percentage reference grid
        for (int i = 1; i < 10; i++) {
            float gx = w * (i / 10f);
            float gy = h * (i / 10f);
            canvas.drawLine(gx, 0, gx, h, gridPaint);
            canvas.drawLine(0, gy, w, gy, gridPaint);
        }

        if (bgBitmap == null && steps.isEmpty() && lastXAbs < 0) {
            canvas.drawText("TAP HERE TO TAP", w / 2f, h * 0.46f, hintPaint);
            canvas.drawText("YOUR UPI PHONE", w / 2f, h * 0.53f, hintPaint);
        }

        // Draw saved tap markers
        float radius = Math.max(20f, w * 0.055f);
        for (int i = 0; i < steps.size(); i++) {
            MacroStep s = steps.get(i);
            if (!MacroStep.ACT_TAP.equals(s.action)) continue;
            float cx = (s.xAbs / 10000f) * w;
            float cy = (s.yAbs / 10000f) * h;
            canvas.drawCircle(cx, cy, radius, s.pauseForPin ? dotOrangePaint : dotGreenPaint);
            canvas.drawCircle(cx, cy, radius, dotStrokePaint);
            float ty = cy - ((textPaint.descent() + textPaint.ascent()) / 2f);
            canvas.drawText(String.valueOf(i + 1), cx, ty, textPaint);
        }

        // Highlight last touched point with yellow ring
        if (lastXAbs >= 0 && lastYAbs >= 0) {
            float lx = (lastXAbs / 10000f) * w;
            float ly = (lastYAbs / 10000f) * h;
            canvas.drawCircle(lx, ly, radius * 1.25f, lastRingPaint);
        }

        canvas.drawRect(2, 2, w - 2, h - 2, borderPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        if (event.getAction() == MotionEvent.ACTION_UP) {
            int w = getWidth();
            int h = getHeight();
            if (w > 0 && h > 0) {
                int xAbs = Math.max(0, Math.min(10000, Math.round((event.getX() / w) * 10000f)));
                int yAbs = Math.max(0, Math.min(10000, Math.round((event.getY() / h) * 10000f)));
                lastXAbs = xAbs;
                lastYAbs = yAbs;
                invalidate();
                if (tapListener != null) {
                    tapListener.onCanvasTapped(xAbs, yAbs);
                }
            }
            return true;
        }
        return super.onTouchEvent(event);
    }
}
