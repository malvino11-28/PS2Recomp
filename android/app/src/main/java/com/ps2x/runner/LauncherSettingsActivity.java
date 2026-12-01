package com.ps2x.runner;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Switch;

import java.util.function.IntConsumer;

public final class LauncherSettingsActivity extends Activity {
    private static final String TAB = "launcher.tab";

    private int selectedTab;
    private LinearLayout tabBody;
    private LauncherUi ui;
    private SharedPreferences preferences;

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
        switch (selectedTab) {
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
