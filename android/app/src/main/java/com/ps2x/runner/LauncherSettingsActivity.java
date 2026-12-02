package com.ps2x.runner;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;

import java.io.IOException;
import java.util.function.IntConsumer;

public final class LauncherSettingsActivity extends Activity {
    private static final String TAB = "launcher.tab";
    private static final int FILES_TAB = 0;
    private static final int PICK_ISO = 1;

    private final Handler mainThread = new Handler(Looper.getMainLooper());
    private final Runnable updateFileOperations = this::refreshFileOperations;
    private boolean visible;
    private int selectedTab;
    private LinearLayout tabBody;
    private LauncherUi ui;
    private SharedPreferences preferences;
    private Button selectIso;
    private Button removeGameData;
    private AlertDialog removalConfirmation;
    private Button confirmCopy;
    private Button cancelImport;
    private TextView fileStatus;
    private TextView importAmounts;
    private ProgressBar fileProgress;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherPreferences.localized(base, LauncherPreferences.language(base)));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new LauncherUi(this);
        preferences = LauncherPreferences.settings(this);
        String[] names = getResources().getStringArray(R.array.launcher_settings_tabs);
        selectedTab = state == null ? 0 : state.getInt(TAB);
        LinearLayout page = ui.column();

        Button back = ui.button(getText(R.string.launcher_back), false);
        back.setOnClickListener(view -> finish());
        ui.append(page, back, 0);
        ui.append(page, ui.text(getText(R.string.launcher_settings), 26, LauncherUi.INK, true), 14);

        TextView tabTitle = ui.text("", 22, LauncherUi.INK, true);
        Button[] tabs = new Button[names.length];
        int columns = getResources().getConfiguration().screenWidthDp >= 660 ? 6 : 3;
        for (int first = 0; first < names.length; first += columns) {
            LinearLayout row = new LinearLayout(this);
            for (int i = first; i < Math.min(names.length, first + columns); i++) {
                final int tab = i;
                Button button = ui.button(names[i], false);
                button.setTextSize(14);
                button.setOnClickListener(view -> select(tab, names, tabs, tabTitle));
                LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, -2, 1);
                if (i != first) {
                    cell.setMarginStart(ui.dp(6));
                }
                row.addView(button, cell);
                tabs[i] = button;
            }
            ui.append(page, row, 8);
        }

        LinearLayout content = ui.column();
        ui.panel(content);
        ui.append(content, tabTitle, 0);
        tabBody = ui.column();
        ui.append(content, tabBody, 8);
        ui.append(page, content, 12);
        select(selectedTab, names, tabs, tabTitle);
        ui.show(page);
    }

    private void select(int index, String[] names, Button[] tabs, TextView title) {
        selectedTab = index;
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setSelected(i == selectedTab);
        }
        title.setText(names[selectedTab]);
        tabBody.removeAllViews();
        mainThread.removeCallbacks(updateFileOperations);
        switch (selectedTab) {
            case FILES_TAB:
                showFiles();
                break;
            case 1:
                showControls();
                break;
            case 2:
                showVideo();
                break;
            case 4:
                showLanguage();
                break;
            default:
                ui.append(tabBody, ui.text(getText(R.string.launcher_soon), 16, LauncherUi.MUTED, false), 0);
        }
    }

    private void showFiles() {
        explanation(R.string.launcher_iso_hint);
        selectIso = ui.button(getText(R.string.launcher_iso_select), true);
        selectIso.setOnClickListener(view -> pickIso());
        ui.append(tabBody, selectIso, 12);
        removeGameData = ui.button(getText(R.string.launcher_remove_data), false);
        removeGameData.setOnClickListener(view -> confirmRemoval());
        ui.append(tabBody, removeGameData, 8);

        fileStatus = ui.text("", 15, LauncherUi.GOLD, false);
        fileStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ui.append(tabBody, fileStatus, 8);
        fileProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        fileProgress.setMax(100);
        fileProgress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ui.append(tabBody, fileProgress, 8);
        importAmounts = ui.text("", 14, LauncherUi.MUTED, false);
        ui.append(tabBody, importAmounts, 4);

        confirmCopy = ui.button(getText(R.string.launcher_iso_copy_confirm), true);
        confirmCopy.setOnClickListener(view -> {
            IsoImportJob job = IsoImportJob.current();
            if (job != null) {
                job.acceptCopy();
                refreshFileOperations();
            }
        });
        ui.append(tabBody, confirmCopy, 8);
        cancelImport = ui.button(getText(R.string.launcher_iso_cancel), false);
        cancelImport.setOnClickListener(view -> {
            IsoImportJob job = IsoImportJob.current();
            if (job != null) {
                job.cancel();
                refreshFileOperations();
            }
        });
        ui.append(tabBody, cancelImport, 8);
        refreshFileOperations();
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        refreshFileOperations();
    }

    @Override
    protected void onStop() {
        visible = false;
        mainThread.removeCallbacks(updateFileOperations);
        if (removalConfirmation != null) {
            removalConfirmation.dismiss();
        }
        super.onStop();
    }

    @SuppressWarnings("deprecation")
    private void pickIso() {
        if (IsoImportJob.isRunning() || GameDataRemovalJob.isRunning()) {
            return;
        }
        // Some providers report ISO files as generic binary data. Validate the selected contents.
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        try {
            startActivityForResult(picker, PICK_ISO);
        } catch (ActivityNotFoundException error) {
            showFileStatus(getText(R.string.launcher_iso_no_picker), true);
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK_ISO && result == RESULT_OK && data != null && data.getData() != null) {
            if (!GameDataRemovalJob.isRunning()) {
                IsoImportJob.start(this, data.getData());
            }
            refreshFileOperations();
        }
    }

    private void confirmRemoval() {
        if (IsoImportJob.isRunning() || GameDataRemovalJob.isRunning()) {
            return;
        }
        CharSequence summary = getText(R.string.launcher_remove_confirm);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.launcher_remove_data)
                .setMessage(summary + "\n\n" + getText(R.string.launcher_remove_estimating))
                .setNegativeButton(R.string.launcher_remove_cancel, null)
                .setPositiveButton(R.string.launcher_remove_continue, (confirmation, button) -> {
                    GameDataRemovalJob.start(this);
                    refreshFileOperations();
                })
                .create();
        removalConfirmation = dialog;
        dialog.setOnDismissListener(confirmation -> removalConfirmation = null);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);

        Context context = getApplicationContext();
        new Thread(() -> {
            long bytes;
            try {
                bytes = GameDataRemovalJob.estimateBytes(context);
            } catch (IOException | SecurityException error) {
                bytes = -1;
            }
            long estimate = bytes;
            runOnUiThread(() -> {
                if (removalConfirmation != dialog || !dialog.isShowing()) {
                    return;
                }
                dialog.setMessage(estimate > 0
                        ? summary + "\n\n" + getString(R.string.launcher_remove_space,
                                Formatter.formatFileSize(this, estimate))
                        : summary);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            });
        }, "Game file size estimate").start();
    }

    private void refreshFileOperations() {
        mainThread.removeCallbacks(updateFileOperations);
        if (selectedTab != FILES_TAB) {
            return;
        }
        IsoImportJob job = IsoImportJob.current();
        IsoImportJob.Outcome outcome = job == null ? null : job.outcome();
        boolean busy = job != null && outcome == null;
        GameDataRemovalJob removal = GameDataRemovalJob.current();
        GameDataRemovalJob.Outcome removalOutcome = removal == null ? null : removal.outcome();
        boolean removing = removal != null && removalOutcome == null;
        selectIso.setEnabled(!busy && !removing);
        removeGameData.setEnabled(!busy && !removing);
        if (removal != null && !busy) {
            refreshRemoval(removalOutcome);
            return;
        }
        if (!busy) {
            confirmCopy.setVisibility(View.GONE);
            cancelImport.setVisibility(View.GONE);
            fileProgress.setVisibility(View.GONE);
            importAmounts.setVisibility(View.GONE);
            if (outcome == IsoImportJob.Outcome.READY) {
                showFileStatus(getText(R.string.launcher_iso_ready), false);
            } else if (outcome == IsoImportJob.Outcome.CANCELLED) {
                showFileStatus(getText(R.string.launcher_iso_cancelled), false);
            } else if (outcome == IsoImportJob.Outcome.FAILED) {
                showFileStatus(getText(importFailureLabel(job.reason())), true);
            } else {
                fileStatus.setVisibility(View.GONE);
            }
            return;
        }

        IsoImportJob.Progress progress = job.progress();
        long copyBytes = job.copySize();
        boolean cancelling = job.isCancelled();
        boolean awaitingCopy = !cancelling && copyBytes >= 0;
        if (cancelling) {
            showFileStatus(getText(R.string.launcher_iso_cancelling), false);
        } else if (awaitingCopy) {
            showFileStatus(getString(R.string.launcher_iso_copy_notice,
                    Formatter.formatFileSize(this, copyBytes)), false);
        } else {
            showFileStatus(getText(importPhaseLabel(progress.phase)), false);
        }
        confirmCopy.setVisibility(awaitingCopy ? View.VISIBLE : View.GONE);
        boolean canCancel = !cancelling && progress.phase != IsoImport.Phase.INSTALLING;
        cancelImport.setVisibility(canCancel ? View.VISIBLE : View.GONE);
        fileProgress.setVisibility(awaitingCopy ? View.GONE : View.VISIBLE);
        boolean showAmounts = !awaitingCopy && !cancelling && progress.total > 0;
        fileProgress.setIndeterminate(!showAmounts);
        importAmounts.setVisibility(showAmounts ? View.VISIBLE : View.GONE);
        if (showAmounts) {
            int percent = (int) Math.min(100, 100.0 * progress.done / progress.total);
            fileProgress.setProgress(percent);
            importAmounts.setText(getString(R.string.launcher_iso_amount,
                    Formatter.formatFileSize(this, progress.done),
                    Formatter.formatFileSize(this, progress.total), percent));
        }
        if (visible) {
            mainThread.postDelayed(updateFileOperations, 250);
        }
    }

    private void refreshRemoval(GameDataRemovalJob.Outcome outcome) {
        confirmCopy.setVisibility(View.GONE);
        cancelImport.setVisibility(View.GONE);
        importAmounts.setVisibility(View.GONE);
        fileProgress.setVisibility(outcome == null ? View.VISIBLE : View.GONE);
        if (outcome == null) {
            fileProgress.setIndeterminate(true);
            showFileStatus(getText(R.string.launcher_remove_in_progress), false);
            if (visible) {
                mainThread.postDelayed(updateFileOperations, 250);
            }
            return;
        }
        switch (outcome) {
            case REMOVED:
                showFileStatus(getText(R.string.launcher_remove_done), false);
                break;
            case INCOMPLETE:
                showFileStatus(getText(R.string.launcher_remove_incomplete), true);
                break;
            case BUSY:
                showFileStatus(getText(R.string.launcher_remove_busy), true);
                break;
            case FAILED:
                showFileStatus(getText(R.string.launcher_remove_failed), true);
                break;
        }
    }

    private void showFileStatus(CharSequence message, boolean failed) {
        if (!TextUtils.equals(fileStatus.getText(), message)) {
            fileStatus.setText(message);
        }
        fileStatus.setTextColor(failed ? LauncherUi.WARNING : LauncherUi.GOLD);
        fileStatus.setVisibility(View.VISIBLE);
    }

    private static int importPhaseLabel(IsoImport.Phase phase) {
        switch (phase) {
            case COPYING:
                return R.string.launcher_iso_copying;
            case EXTRACTING:
                return R.string.launcher_iso_extracting;
            case INSTALLING:
                return R.string.launcher_iso_installing;
            case VALIDATING:
            default:
                return R.string.launcher_iso_validating;
        }
    }

    private static int importFailureLabel(IsoImport.Reason reason) {
        switch (reason) {
            case UNSUPPORTED_DISC:
                return R.string.launcher_iso_unsupported;
            case INVALID_ISO:
                return R.string.launcher_iso_invalid;
            case NO_SPACE:
                return R.string.launcher_iso_no_space;
            case SIZE_UNKNOWN:
                return R.string.launcher_iso_size_unknown;
            case STORAGE_UNAVAILABLE:
                return R.string.launcher_iso_storage;
            case BUSY:
                return R.string.launcher_iso_busy;
            case IO:
            default:
                return R.string.launcher_iso_io;
        }
    }

    private void showControls() {
        Switch toggle = new Switch(this);
        toggle.setText(R.string.launcher_touch);
        toggle.setTextColor(LauncherUi.INK);
        toggle.setMinHeight(ui.dp(48));
        toggle.setChecked(preferences.getBoolean(LauncherPreferences.TOUCH, true));
        toggle.setOnCheckedChangeListener((button, checked) -> preferences.edit()
                .putBoolean(LauncherPreferences.TOUCH, checked).apply());
        ui.append(tabBody, toggle, 0);
        explanation(R.string.launcher_touch_info);
    }

    private void showVideo() {
        ui.append(tabBody, ui.text(getText(R.string.launcher_filter_title), 16, LauncherUi.INK, false), 0);
        choices(R.string.launcher_filter_point, R.string.launcher_filter_linear,
                preferences.getBoolean(LauncherPreferences.SMOOTH, false) ? 1 : 0,
                selected -> preferences.edit().putBoolean(LauncherPreferences.SMOOTH, selected == 1).apply());
        explanation(R.string.launcher_filter_info);
    }

    private void showLanguage() {
        boolean english = LauncherPreferences.ENGLISH.equals(LauncherPreferences.language(this));
        choices(R.string.launcher_pt, R.string.launcher_en, english ? 1 : 0, selected -> {
            preferences.edit().putString(LauncherPreferences.LANGUAGE,
                    selected == 1 ? LauncherPreferences.ENGLISH : LauncherPreferences.PORTUGUESE).apply();
            recreate();
        });
        explanation(R.string.launcher_language_scope);
    }

    private void choices(int first, int second, int selected, IntConsumer change) {
        RadioGroup group = new RadioGroup(this);
        int[] labels = {first, second};
        int[] ids = {View.generateViewId(), View.generateViewId()};
        for (int i = 0; i < labels.length; i++) {
            RadioButton option = new RadioButton(this);
            option.setId(ids[i]);
            option.setText(labels[i]);
            option.setTextColor(LauncherUi.INK);
            option.setMinHeight(ui.dp(48));
            group.addView(option, new RadioGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        group.check(ids[selected]);
        group.setOnCheckedChangeListener((view, id) -> {
            if (id != View.NO_ID) {
                change.accept(id == ids[1] ? 1 : 0);
            }
        });
        ui.append(tabBody, group, 4);
    }

    private void explanation(int label) {
        ui.append(tabBody, ui.text(getText(label), 14, LauncherUi.MUTED, false), 6);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putInt(TAB, selectedTab);
        super.onSaveInstanceState(state);
    }
}
