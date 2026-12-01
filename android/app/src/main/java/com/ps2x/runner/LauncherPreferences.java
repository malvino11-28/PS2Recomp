package com.ps2x.runner;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.LocaleList;

import java.util.Locale;

final class LauncherPreferences {
    static final String LANGUAGE = "language";
    static final String SMOOTH = "smooth";
    static final String TOUCH = "touch";
    static final String PORTUGUESE = "pt-BR";
    static final String ENGLISH = "en";

    static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("launcher", Context.MODE_PRIVATE);
    }

    static String language(Context context) {
        return settings(context).getString(LANGUAGE, PORTUGUESE);
    }

    static Context localized(Context context, String language) {
        Locale locale = Locale.forLanguageTag(ENGLISH.equals(language) ? ENGLISH : PORTUGUESE);
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        configuration.setLocales(new LocaleList(locale));
        return context.createConfigurationContext(configuration);
    }

    // The game runs in a separate process. Pass a snapshot at launch.
    static Intent gameIntent(Context context) {
        SharedPreferences settings = settings(context);
        return new Intent(context, GameActivity.class)
                .putExtra(LANGUAGE, language(context))
                .putExtra(SMOOTH, settings.getBoolean(SMOOTH, false))
                .putExtra(TOUCH, settings.getBoolean(TOUCH, true));
    }
}
