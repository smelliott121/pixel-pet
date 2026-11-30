package com.smelliott.pixelpet;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.RemoteViews;

import java.util.TimeZone;

/** Android glue: saving, drawing the widget, alarms and "beeps". */
final class Pet {
    private Pet() {}

    static final String ACT_FEED = "com.smelliott.pixelpet.FEED";
    static final String ACT_PLAY = "com.smelliott.pixelpet.PLAY";
    static final String ACT_CLEAN = "com.smelliott.pixelpet.CLEAN";
    static final String ACT_MEDS = "com.smelliott.pixelpet.MEDS";
    static final String ACT_LIGHT = "com.smelliott.pixelpet.LIGHT";
    static final String ACT_POKE = "com.smelliott.pixelpet.POKE";
    static final String ACT_TICK = "com.smelliott.pixelpet.TICK";

    static final int SCALE = 8;
    static final int COLOR_BG = 0xFF9EAE82, COLOR_OFF = 0xFF93A378, COLOR_ON = 0xFF232A1C;
    static final int COLOR_BG_DARK = 0xFF232A1C, COLOR_OFF_DARK = 0xFF2A3222, COLOR_ON_DARK = 0xFF55604A;

    static final long REACTION_MS = 2600;
    private static final String PREFS = "pixelpet";
    private static final String CHANNEL = "beeps";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    // ------------------------------------------------------------ storage

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static synchronized PetState load(Context c) {
        return PetState.parse(prefs(c).getString("state", null), System.currentTimeMillis());
    }

    static synchronized void save(Context c, PetState s) {
        prefs(c).edit().putString("state", s.serialize()).commit();
    }

    /** Load, catch up on elapsed time, save. */
    static synchronized PetState current(Context c) {
        PetState s = load(c);
        s.simulate(System.currentTimeMillis(), TimeZone.getDefault());
        save(c, s);
        return s;
    }

    /** -1 = random (never the same as last time), otherwise a fixed species. */
    static int nextSpecies(Context c) {
        return prefs(c).getInt("nextSpecies", -1);
    }

    static void setNextSpecies(Context c, int species) {
        prefs(c).edit().putInt("nextSpecies", species).apply();
    }

    static PetState nextEgg(Context c, PetState old) {
        PetState egg = PetState.newEgg(System.currentTimeMillis(), old.generation + 1,
                old.species, nextSpecies(c));
        egg.bedtime = old.bedtime;
        egg.wakeTime = old.wakeTime;
        return egg;
    }

    static boolean beepsOn(Context c) {
        return prefs(c).getBoolean("beeps", true);
    }

    static void setBeeps(Context c, boolean on) {
        prefs(c).edit().putBoolean("beeps", on).apply();
    }

    // ------------------------------------------------------------ actions

    /** Run a button press. Redraws the widget with a short reaction, then back to normal. */
    static int perform(Context ctx, String action, final Runnable done) {
        final Context app = ctx.getApplicationContext();
        long now = System.currentTimeMillis();
        PetState s;
        int r;
        synchronized (Pet.class) {
            s = load(app);
            s.simulate(now, TimeZone.getDefault());
            r = apply(s, action);
            if (r == PetState.R_HATCH) {
                s = nextEgg(app, s);
                tickSoon(app, (PetState.EGG_MINUTES + 1) * 60000L);
            }
            save(app, s);
        }
        drawWidgets(app, s, r);
        updateAlerts(app, s);
        if (r != PetState.R_NONE && r != PetState.R_LIGHT && r != PetState.R_HATCH) {
            MAIN.postDelayed(new Runnable() {
                @Override public void run() {
                    try {
                        drawWidgets(app, current(app), PetState.R_NONE);
                    } finally {
                        if (done != null) done.run();
                    }
                }
            }, REACTION_MS);
        } else if (done != null) {
            done.run();
        }
        return r;
    }

    private static int apply(PetState s, String action) {
        if (ACT_FEED.equals(action)) return s.feed();
        if (ACT_PLAY.equals(action)) return s.play();
        if (ACT_CLEAN.equals(action)) return s.clean();
        if (ACT_MEDS.equals(action)) return s.medicine();
        if (ACT_LIGHT.equals(action)) return s.light();
        if (ACT_POKE.equals(action)) return s.poke();
        return PetState.R_NONE;
    }

    static void tick(Context ctx) {
        Context app = ctx.getApplicationContext();
        PetState s = current(app);
        drawWidgets(app, s, PetState.R_NONE);
        updateAlerts(app, s);
        if (s.stage == PetState.EGG) tickSoon(app, 60000L);
    }

    // ------------------------------------------------------------ drawing

    static Bitmap render(Screen s) {
        int w = Screen.W * SCALE, h = Screen.H * SCALE;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        p.setAntiAlias(false);
        c.drawColor(s.dark ? COLOR_BG_DARK : COLOR_BG);
        int on = s.dark ? COLOR_ON_DARK : COLOR_ON;
        int off = s.dark ? COLOR_OFF_DARK : COLOR_OFF;
        for (int y = 0; y < Screen.H; y++) {
            for (int x = 0; x < Screen.W; x++) {
                p.setColor(s.px[y][x] ? on : off);
                c.drawRect(x * SCALE, y * SCALE, x * SCALE + SCALE - 1, y * SCALE + SCALE - 1, p);
            }
        }
        return b;
    }

    static String title(PetState s, long now) {
        if (s.stage == PetState.EGG) return "EGG  ·  GEN " + s.generation;
        if (s.stage == PetState.DEAD) return "R.I.P.  ·  GEN " + s.generation;
        long days = s.ageMinutes(now) / 1440L;
        return (s.needsAttention() ? "! " : "") + s.stageName() + " · " + days + "d · " + s.weight + "g";
    }

    static String stats(PetState s) {
        if (s.stage == PetState.EGG) return "What's inside? Hatching soon…";
        if (s.stage == PetState.DEAD) return "It " + s.deathCause + ". Tap screen for a new egg.";
        return "FOOD " + hearts(s.hunger) + "   JOY " + hearts(s.happy);
    }

    static String hearts(int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < PetState.MAX_HEARTS; i++) b.append(i < n ? '♥' : '♡');
        return b.toString();
    }

    static void drawWidgets(Context ctx, PetState s, int reaction) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = allWidgetIds(ctx);
        if (ids.length == 0) return;
        long now = System.currentTimeMillis();
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_pet);
        Screen s0 = Screen.compose(s, 0, reaction);
        Screen s1 = Screen.compose(s, 1, reaction);
        v.setImageViewBitmap(R.id.lcd0, render(s0));
        v.setImageViewBitmap(R.id.lcd1, render(s1));
        v.setInt(R.id.lcd_frame, "setBackgroundResource",
                s0.dark ? R.drawable.lcd_bezel_dark : R.drawable.lcd_bezel);
        v.setTextViewText(R.id.title, title(s, now));
        v.setTextViewText(R.id.stats, stats(s));
        v.setTextViewText(R.id.btn_light, s.lightsOn ? "LIGHT" : "DARK");
        v.setOnClickPendingIntent(R.id.btn_feed, broadcast(ctx, ACT_FEED, 1));
        v.setOnClickPendingIntent(R.id.btn_play, broadcast(ctx, ACT_PLAY, 2));
        v.setOnClickPendingIntent(R.id.btn_clean, broadcast(ctx, ACT_CLEAN, 3));
        v.setOnClickPendingIntent(R.id.btn_meds, broadcast(ctx, ACT_MEDS, 4));
        v.setOnClickPendingIntent(R.id.btn_light, broadcast(ctx, ACT_LIGHT, 5));
        v.setOnClickPendingIntent(R.id.lcd_frame, broadcast(ctx, ACT_POKE, 6));
        mgr.updateAppWidget(ids, v);
    }

    /** Ids of every placed widget: home screen ones and Flip cover screen ones. */
    static int[] allWidgetIds(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] home = mgr.getAppWidgetIds(new ComponentName(ctx, PetWidget.class));
        int[] cover = mgr.getAppWidgetIds(new ComponentName(ctx, CoverPetWidget.class));
        if (home == null) home = new int[0];
        if (cover == null) cover = new int[0];
        int[] all = new int[home.length + cover.length];
        System.arraycopy(home, 0, all, 0, home.length);
        System.arraycopy(cover, 0, all, home.length, cover.length);
        return all;
    }

    static PendingIntent broadcast(Context ctx, String action, int code) {
        Intent i = new Intent(ctx, PetWidget.class).setAction(action);
        return PendingIntent.getBroadcast(ctx, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // ------------------------------------------------------------ alarms

    static void schedule(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
                AlarmManager.INTERVAL_FIFTEEN_MINUTES, broadcast(ctx, ACT_TICK, 99));
    }

    static void tickSoon(Context ctx, long delayMs) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + delayMs,
                broadcast(ctx, ACT_TICK, 98));
    }

    static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(broadcast(ctx, ACT_TICK, 99));
    }

    // ------------------------------------------------------------ beeps

    static boolean canNotify(Context c) {
        if (Build.VERSION.SDK_INT < 33) return true;
        return c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    static void updateAlerts(Context ctx, PetState s) {
        SharedPreferences sp = prefs(ctx);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        boolean needs = s.needsAttention();
        boolean dead = s.stage == PetState.DEAD;
        String key = needs ? s.attentionReason() : "";
        String lastKey = sp.getString("alertKey", "");
        boolean wasDead = sp.getBoolean("wasDead", false);

        if (beepsOn(ctx) && canNotify(ctx)) {
            if (dead && !wasDead) {
                beep(ctx, nm, "Your pet " + s.deathCause, "Tap the screen on the widget to start a new egg.");
            } else if (needs && !key.equals(lastKey)) {
                beep(ctx, nm, s.stageName() + " " + key, "Sort it from your widget.");
            }
        }
        if (!needs && !dead) nm.cancel(1);
        sp.edit().putString("alertKey", key).putBoolean("wasDead", dead).apply();
    }

    private static void beep(Context ctx, NotificationManager nm, String title, String text) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Pet beeps",
                    NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("When your pet needs you");
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_pet)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        nm.notify(1, n);
    }
}
