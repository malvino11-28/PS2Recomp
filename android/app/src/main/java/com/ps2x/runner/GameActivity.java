package com.ps2x.runner;

import android.app.NativeActivity;
import android.content.Intent;
import android.os.Bundle;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupWindow;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;

public final class GameActivity extends NativeActivity {
    private VirtualPadView pad;
    private PopupWindow overlay;
    private boolean resumed;
    private GameDataLock gameDataLock;
    private boolean nativeGameAllowed;

    private static native void updatePad(float x, float y, boolean stick, int buttons);
    private static native void resetPad();

    @Override
    protected void onCreate(Bundle state) {
        Intent intent = getIntent();
        int failure = prepareGameFiles();
        nativeGameAllowed = failure == 0;
        String language = intent.getStringExtra(LauncherPreferences.LANGUAGE);
        boolean touch = nativeGameAllowed && intent.getBooleanExtra(LauncherPreferences.TOUCH, true);
        if (nativeGameAllowed) {
            try {
                Os.setenv("PS2X_ANDROID_TEXTURE_FILTER",
                        intent.getBooleanExtra(LauncherPreferences.SMOOTH, false) ? "bilinear" : "point", true);
            } catch (ErrnoException error) {
                throw new IllegalStateException("Could not configure the Android renderer", error);
            }
        }
        if (touch) {
            System.loadLibrary("ps2EntryRunner");
            resetPad();
        }
        super.onCreate(state);
        if (!nativeGameAllowed) {
            Toast.makeText(LauncherPreferences.localized(this, language), failure, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        if (touch) {
            pad = new VirtualPadView(LauncherPreferences.localized(this, language), GameActivity::updatePad);
            // NativeActivity owns the main window's Surface and input queue.
            overlay = new PopupWindow(pad, ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT, false);
            overlay.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            overlay.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        }
    }

    private int prepareGameFiles() {
        try {
            gameDataLock = GameDataLock.tryAcquire(this);
            if (gameDataLock == null) {
                return R.string.launcher_remove_busy;
            }
            IsoImport.recoverLocked(this);
            return new File(getString(R.string.ps2x_boot_elf)).isFile()
                    ? 0 : R.string.launcher_files_not_found;
        } catch (IOException | SecurityException error) {
            Log.w("GameActivity", "Could not prepare game storage", error);
            return R.string.launcher_cannot_check;
        }
    }

    // The NativeActivity entry point calls this before starting the raylib worker.
    @SuppressWarnings("unused")
    private boolean canStartNativeGame() {
        return nativeGameAllowed;
    }

    @Override
    protected void onDestroy() {
        // NativeActivity tears down the raylib worker synchronously.
        super.onDestroy();
        if (gameDataLock != null) {
            try {
                gameDataLock.close();
            } catch (IOException error) {
                Log.w("GameActivity", "Could not close the game storage lock", error);
            }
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
