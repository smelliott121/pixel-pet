package com.smelliott.pixelpet;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;

/** The home screen widget. All buttons are handled here without opening the app. */
public class PetWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        Pet.tick(ctx);
        Pet.schedule(ctx);
    }

    @Override
    public void onEnabled(Context ctx) {
        Pet.schedule(ctx);
    }

    @Override
    public void onDisabled(Context ctx) {
        // Keep the pet ticking while a widget is still placed on the other screen.
        if (Pet.allWidgetIds(ctx).length == 0) Pet.cancel(ctx);
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String a = intent.getAction();
        if (a == null) {
            super.onReceive(ctx, intent);
            return;
        }
        switch (a) {
            case Pet.ACT_TICK:
                Pet.tick(ctx);
                return;
            case Intent.ACTION_BOOT_COMPLETED:
            case Intent.ACTION_MY_PACKAGE_REPLACED:
                Pet.tick(ctx);
                Pet.schedule(ctx);
                return;
            case Pet.ACT_FEED:
            case Pet.ACT_PLAY:
            case Pet.ACT_CLEAN:
            case Pet.ACT_MEDS:
            case Pet.ACT_LIGHT:
            case Pet.ACT_POKE:
                final PendingResult pr = goAsync();
                Pet.perform(ctx, a, new Runnable() {
                    @Override public void run() {
                        pr.finish();
                    }
                });
                return;
            default:
                super.onReceive(ctx, intent);
        }
    }
}
