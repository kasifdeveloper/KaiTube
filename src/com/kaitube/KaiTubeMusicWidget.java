package com.kaitube;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/**
 * Single unified KaiTube Music home screen widget provider.
 * Supports 21 live-switchable visual styles (Style 0 Material You Expressive + NT 1..NT 20),
 * Adaptive Wallpaper (Material You Monet) toggle, live + tap-to-seek progress,
 * synced lyrics, queue timeline, smart tabs, mood chips, clock, sleep timer,
 * live volume deck, weekly listening stats, Lo-fi radio tuner, voice search, and offline download monitor.
 */
public class KaiTubeMusicWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        KaiTubeWidgetHelper.pushUpdate(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager,
                                          int appWidgetId, Bundle newOptions) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions);
        KaiTubeWidgetHelper.pushUpdate(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        if (action.startsWith("com.kaitube.WIDGET_")) {
            KaiTubeWidgetHelper.handleAction(context, intent);
        }
    }
}
