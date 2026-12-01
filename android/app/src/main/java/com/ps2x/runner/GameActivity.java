package com.ps2x.runner;

import android.app.NativeActivity;
import android.content.Intent;
import android.os.Bundle;
import android.system.ErrnoException;
import android.system.Os;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupWindow;

public final class GameActivity extends NativeActivity {
    private VirtualPadView pad;
    private PopupWindow overlay;
    private boolean resumed;

    private static native void updatePad(float x, float y, boolean stick, int buttons);
    private static native void resetPad();

    @Override
    protected void onCreate(Bundle state) {
        Intent intent = getIntent();
        boolean touch = intent.getBooleanExtra(LauncherPreferences.TOUCH, true);
        try {
            Os.setenv("PS2X_ANDROID_TEXTURE_FILTER",
                    intent.getBooleanExtra(LauncherPreferences.SMOOTH, false) ? "bilinear" : "point", true);
        } catch (ErrnoException error) {
            throw new IllegalStateException("Could not configure the Android renderer", error);
        }
        if (touch) {
            System.loadLibrary("ps2EntryRunner");
            resetPad();
        }
        super.onCreate(state);
        if (touch) {
            pad = new VirtualPadView(LauncherPreferences.localized(this,
                    intent.getStringExtra(LauncherPreferences.LANGUAGE)), GameActivity::updatePad);
            // NativeActivity owns the main window's Surface and input queue.
            overlay = new PopupWindow(pad, ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT, false);
            overlay.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            overlay.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        showPad();
    }

    @Override
    protected void onPause() {
        resumed = false;
        clearPad();
        if (overlay != null) {
            overlay.dismiss();
        }
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) {
            showPad();
        } else {
            clearPad();
        }
    }

    private void showPad() {
        View decor = getWindow().getDecorView();
        if (resumed && overlay != null && !overlay.isShowing()
                && decor.hasWindowFocus() && decor.getWindowToken() != null) {
            overlay.showAtLocation(decor, Gravity.TOP | Gravity.START, 0, 0);
        }
    }

    private void clearPad() {
        if (pad != null) {
            pad.clear();
            resetPad();
        }
    }
}
