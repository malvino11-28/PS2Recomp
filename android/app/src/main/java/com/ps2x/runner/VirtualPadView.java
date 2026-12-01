package com.ps2x.runner;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.DisplayCutout;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import java.util.Arrays;

final class VirtualPadView extends View {
    interface Listener {
        void update(float x, float y, boolean stick, int buttons);
    }

    private final Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF[] buttons = {new RectF(), new RectF(), new RectF()};
    private final int[] buttonPointers = {-1, -1, -1};
    private final String[] labels;
    private int stickPointer = -1;
    private float x;
    private float y;
    private float centerX;
    private float centerY;
    private float radius;
    private int leftInset;
    private int rightInset;
    private int bottomInset;

    VirtualPadView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        labels = new String[]{context.getString(R.string.pad_attack),
                context.getString(R.string.pad_confirm), context.getString(R.string.pad_start)};
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
                13, getResources().getDisplayMetrics()));
        paint.setTextAlign(Paint.Align.CENTER);
        setContentDescription(context.getString(R.string.pad_overlay));
    }

    private float dp(float size) {
        return size * getResources().getDisplayMetrics().density;
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        DisplayCutout cutout = insets.getDisplayCutout();
        leftInset = insets.getSystemWindowInsetLeft();
        rightInset = insets.getSystemWindowInsetRight();
        bottomInset = insets.getSystemWindowInsetBottom();
        if (cutout != null) {
            leftInset = Math.max(leftInset, cutout.getSafeInsetLeft());
            rightInset = Math.max(rightInset, cutout.getSafeInsetRight());
            bottomInset = Math.max(bottomInset, cutout.getSafeInsetBottom());
        }
        placeControls();
        return insets;
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        placeControls();
    }

    private void placeControls() {
        float edge = dp(18);
        radius = Math.min(dp(68), getHeight() * 0.20f);
        centerX = leftInset + edge + radius;
        centerY = getHeight() - bottomInset - edge - radius;
        float right = getWidth() - rightInset - edge;
        float height = Math.min(dp(50), getHeight() * 0.16f);
        float bottom = getHeight() - bottomInset - edge;
        for (RectF button : buttons) {
            button.set(right - dp(122), bottom - height, right, bottom);
            bottom -= height + dp(8);
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        paint.setColor(0x8040222d);
        canvas.drawCircle(centerX, centerY, radius, paint);
        paint.setColor(stickPointer >= 0 ? 0xeeeaab98 : 0xbbeaab98);
        canvas.drawCircle(centerX + x * radius * 0.65f,
                centerY + y * radius * 0.65f, radius * 0.34f, paint);
        for (int i = 0; i < buttons.length; i++) {
            RectF button = buttons[i];
            paint.setColor(buttonPointers[i] < 0 ? 0xaa371b27 : 0xdd95334a);
            canvas.drawRoundRect(button, dp(10), dp(10), paint);
            paint.setColor(0xffffebe0);
            canvas.drawText(labels[i], button.centerX(),
                    button.centerY() - (paint.ascent() + paint.descent()) / 2, paint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int index = event.getActionIndex();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            float tx = event.getX(index);
            float ty = event.getY(index);
            int id = event.getPointerId(index);
            if (stickPointer < 0 && radius > 0 && Math.hypot(tx - centerX, ty - centerY) <= radius) {
                stickPointer = id;
            } else {
                boolean hit = false;
                for (int i = 0; i < buttons.length; i++) {
                    if (buttonPointers[i] < 0 && buttons[i].contains(tx, ty)) {
                        buttonPointers[i] = id;
                        hit = true;
                        break;
                    }
                }
                if (!hit && action == MotionEvent.ACTION_DOWN) {
                    return false;
                }
            }
        } else if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            clear();
            return true;
        } else if (action == MotionEvent.ACTION_POINTER_UP) {
            int id = event.getPointerId(index);
            if (stickPointer == id) {
                stickPointer = -1;
            }
            for (int i = 0; i < buttonPointers.length; i++) {
                if (buttonPointers[i] == id) {
                    buttonPointers[i] = -1;
                }
            }
        }

        int stickIndex = stickPointer < 0 ? -1 : event.findPointerIndex(stickPointer);
        x = y = 0;
        if (stickIndex >= 0 && radius > 0) {
            float dx = (event.getX(stickIndex) - centerX) / radius;
            float dy = (event.getY(stickIndex) - centerY) / radius;
            float scale = Math.max(1f, (float) Math.hypot(dx, dy));
            x = dx / scale;
            y = dy / scale;
        }
        publish();
        return true;
    }

    void clear() {
        Arrays.fill(buttonPointers, -1);
        stickPointer = -1;
        x = y = 0;
        publish();
    }

    private void publish() {
        int mask = 0;
        for (int i = 0; i < buttonPointers.length; i++) {
            if (buttonPointers[i] >= 0) {
                mask |= 1 << i;
            }
        }
        listener.update(x, y, stickPointer >= 0, mask);
        invalidate();
    }
}
