package com.ps2x.runner;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class LauncherSettingsActivity extends Activity {
    private static final String TAB = "launcher.tab";

    private int selectedTab;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LauncherUi ui = new LauncherUi(this);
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
        ui.append(content, ui.text(getText(R.string.launcher_soon), 16, LauncherUi.MUTED, false), 8);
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
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putInt(TAB, selectedTab);
        super.onSaveInstanceState(state);
    }
}
