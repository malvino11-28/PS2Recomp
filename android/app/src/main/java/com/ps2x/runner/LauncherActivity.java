package com.ps2x.runner;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class LauncherActivity extends Activity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainThread = new Handler(Looper.getMainLooper());
    private final Runnable refreshAfterFileOperation = this::pollFileOperation;
    private boolean resumed;
    private Future<?> fileCheck;
    private String displayedLanguage;
    private int checkId;
    private Button play;
    private Button retry;
    private TextView gameStatus;
    private TextView region;
    private TextView details;
    private TextView copyHint;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherPreferences.localized(base, LauncherPreferences.language(base)));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        displayedLanguage = LauncherPreferences.language(this);
        LauncherUi ui = new LauncherUi(this);
        Configuration config = getResources().getConfiguration();
        boolean wide = config.orientation == Configuration.ORIENTATION_LANDSCAPE
                && config.screenWidthDp >= 570;

        LinearLayout hero = ui.column();
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView title = ui.text(getText(R.string.launcher_title), 28, LauncherUi.INK, true);
        title.setGravity(Gravity.CENTER);
        ui.append(hero, title, 0);
        TextView version = ui.text(versionLabel(), 14, LauncherUi.GOLD, false);
        version.setGravity(Gravity.CENTER);
        ui.append(hero, version, 5);

        ImageView dragon = new ImageView(this);
        dragon.setImageResource(R.drawable.launcher_dragon);
        dragon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        dragon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int emblem = wide ? Math.max(124, Math.min(210, config.screenHeightDp - 120)) : 176;
        LinearLayout.LayoutParams imageParams = new LinearLayout.LayoutParams(ui.dp(emblem), ui.dp(emblem));
        imageParams.topMargin = ui.dp(8);
        hero.addView(dragon, imageParams);

        LinearLayout menu = ui.column();
        play = ui.button(getText(R.string.launcher_play), true);
        play.setEnabled(false);
        play.setOnClickListener(view -> {
            if (fileOperationRunning()) {
                refreshGameFiles();
                return;
            }
            play.setEnabled(false);
            startActivity(LauncherPreferences.gameIntent(this));
        });
        ui.append(menu, play, 0);
        Button settings = ui.button(getText(R.string.launcher_settings), false);
        settings.setOnClickListener(view -> startActivity(new Intent(this, LauncherSettingsActivity.class)));
        ui.append(menu, settings, 8);
        Button exit = ui.button(getText(R.string.launcher_exit), false);
        exit.setOnClickListener(view -> finishAndRemoveTask());
        ui.append(menu, exit, 8);

        LinearLayout status = ui.column();
        ui.panel(status);
        gameStatus = ui.text(getText(R.string.launcher_checking), 16, LauncherUi.GOLD, true);
        gameStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ui.append(status, gameStatus, 0);
        region = ui.text("", 14, LauncherUi.MUTED, false);
        ui.append(status, region, 4);
        details = ui.text("", 14, LauncherUi.WARNING, false);
        ui.append(status, details, 6);
        copyHint = ui.text(getText(R.string.launcher_copy_hint), 13, LauncherUi.MUTED, false);
        ui.append(status, copyHint, 5);
        retry = ui.button(getText(R.string.launcher_retry), false);
        retry.setOnClickListener(view -> refreshGameFiles());
        ui.append(status, retry, 8);
        ui.append(menu, status, 12);

        LinearLayout page = ui.column();
        if (wide) {
            page.setOrientation(LinearLayout.HORIZONTAL);
            page.setGravity(Gravity.CENTER_VERTICAL);
            page.addView(hero, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams menuParams = new LinearLayout.LayoutParams(0, -2, 1);
            menuParams.setMarginStart(ui.dp(28));
            page.addView(menu, menuParams);
        } else {
            ui.append(page, hero, 0);
            ui.append(page, menu, 12);
        }
        ui.show(page);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (!displayedLanguage.equals(LauncherPreferences.language(this))) {
            recreate();
            return;
        }
        refreshGameFiles();
    }

    @Override
    protected void onPause() {
        resumed = false;
        mainThread.removeCallbacks(refreshAfterFileOperation);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private CharSequence versionLabel() {
        try {
            String name = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (name != null && !name.isEmpty()) {
                return getString(R.string.launcher_version, name);
            }
        } catch (PackageManager.NameNotFoundException ignored) {
            // The launcher normally finds its own package.
        }
        return getText(R.string.launcher_version_unknown);
    }

    private void refreshGameFiles() {
        mainThread.removeCallbacks(refreshAfterFileOperation);
        int id = ++checkId;
        if (fileCheck != null) {
            fileCheck.cancel(true);
            fileCheck = null;
        }
        play.setEnabled(false);
        gameStatus.setTextColor(LauncherUi.GOLD);
        gameStatus.setText(R.string.launcher_checking);
        region.setVisibility(View.GONE);
        details.setVisibility(View.GONE);
        copyHint.setVisibility(View.GONE);
        retry.setVisibility(View.GONE);

        if (fileOperationRunning()) {
            showFileOperationInProgress();
            return;
        }

        File elf = new File(getString(R.string.ps2x_boot_elf)).getAbsoluteFile();
        fileCheck = executor.submit(() -> {
            GameFiles.Result result;
            try (InputStream inventory = getResources().openRawResource(R.raw.drakengard_usa_files)) {
                result = IsoImport.recover(getApplicationContext()) ? GameFiles.inspect(elf, inventory) : null;
            } catch (IOException error) {
                result = new GameFiles.Result(GameFiles.State.CHECK_FAILED, false, null);
            }
            GameFiles.Result checked = result;
            runOnUiThread(() -> {
                if (resumed && id == checkId && !isFinishing()) {
                    if (checked == null || fileOperationRunning()) {
                        showFileOperationInProgress();
                    } else {
                        displayResult(checked);
                    }
                }
            });
        });
    }

    private static boolean fileOperationRunning() {
        return IsoImportJob.isRunning() || GameDataRemovalJob.isRunning();
    }

    private void showFileOperationInProgress() {
        gameStatus.setText(GameDataRemovalJob.isRunning() ? R.string.launcher_remove_in_progress
                : IsoImportJob.isRunning() ? R.string.launcher_iso_in_progress
                : R.string.launcher_checking);
        mainThread.postDelayed(refreshAfterFileOperation, 350);
    }

    private void pollFileOperation() {
        if (fileOperationRunning()) {
            mainThread.postDelayed(refreshAfterFileOperation, 350);
        } else {
            refreshGameFiles();
        }
    }

    private void displayResult(GameFiles.Result result) {
        boolean ready = result.state == GameFiles.State.READY;
        gameStatus.setText(ready ? R.string.launcher_ready
                : result.state == GameFiles.State.CHECK_FAILED
                    ? R.string.launcher_cannot_check
                    : result.state == GameFiles.State.BOOT_MISSING
                        ? R.string.launcher_files_not_found : R.string.launcher_incomplete);
        gameStatus.setTextColor(ready ? LauncherUi.GOLD : LauncherUi.WARNING);
        region.setText(result.recognized ? R.string.launcher_region_usa : R.string.launcher_region_unknown);
        region.setVisibility(View.VISIBLE);
        if (result.state == GameFiles.State.BOOT_UNSUPPORTED) {
            details.setText(R.string.launcher_unsupported);
            details.setVisibility(View.VISIBLE);
        } else if (result.filename != null) {
            details.setText(getString(R.string.launcher_missing_file, result.filename));
            details.setVisibility(View.VISIBLE);
        }
        copyHint.setVisibility(ready ? View.GONE : View.VISIBLE);
        retry.setVisibility(ready ? View.GONE : View.VISIBLE);
        play.setEnabled(ready);
    }
}
