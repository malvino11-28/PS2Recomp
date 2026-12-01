package com.ps2x.runner;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class LauncherUi {
    static final int INK = 0xfff8ebdf;
    static final int MUTED = 0xffcfb8bb;
    static final int GOLD = 0xffe7ba8d;
    static final int WARNING = 0xffffb4ba;

    private final Activity activity;

    LauncherUi(Activity activity) {
        this.activity = activity;
    }

    int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    LinearLayout column() {
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    void show(LinearLayout page) {
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{0xff261019, 0xff100b10}));
        FrameLayout stage = new FrameLayout(activity);
        stage.setPadding(dp(20), dp(18), dp(20), dp(18));
        int available = activity.getResources().getConfiguration().screenWidthDp - 40;
        int width = available > 0 ? dp(Math.min(available, 900)) : ViewGroup.LayoutParams.MATCH_PARENT;
        stage.addView(page, new FrameLayout.LayoutParams(
                width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        scroll.addView(stage);
        activity.setContentView(scroll);
    }

    TextView text(CharSequence label, float size, int color, boolean heading) {
        TextView view = new TextView(activity);
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(heading ? "serif" : "sans-serif",
                heading ? Typeface.BOLD : Typeface.NORMAL));
        if (heading) {
            view.setAccessibilityHeading(true);
        }
        return view;
    }

    Button button(CharSequence label, boolean primary) {
        Button button = new Button(activity);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(new ColorStateList(new int[][]{
                {-android.R.attr.state_enabled}, {}
        }, new int[]{MUTED, INK}));
        button.setMinHeight(dp(50));
        button.setPadding(dp(8), dp(8), dp(8), dp(8));
        button.setStateListAnimator(null);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled}, shape(0xff2c1b21, 0xff62404a));
        states.addState(new int[]{android.R.attr.state_focused}, shape(0xff57303d, GOLD));
        states.addState(new int[]{android.R.attr.state_selected}, shape(0xff672432, GOLD));
        states.addState(new int[]{}, primary ? shape(0xffa92d43, 0xffd87278)
                : shape(0xff311b25, 0xff82505a));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40ffd9bb), states, null));
        return button;
    }

    void panel(LinearLayout view) {
        view.setBackground(shape(0xff21131a, 0xff65404b));
        view.setPadding(dp(16), dp(12), dp(16), dp(12));
    }

    void append(LinearLayout column, android.view.View view, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(top);
        column.addView(view, params);
    }

    private GradientDrawable shape(int fill, int line) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(8));
        background.setStroke(dp(1), line);
        return background;
    }
}
