package com.smelliott.pixelpet;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Optional full-size view and settings. The widget works without ever opening this. */
public class MainActivity extends Activity {

    private static final int SHELL = 0xFFE8A0BF, INK = 0xFF3B2A4A;

    private final Handler h = new Handler(Looper.getMainLooper());
    private ImageView lcd;
    private TextView title, stats;
    private Button lightBtn, bedBtn, wakeBtn, permBtn, speciesBtn;
    private PetState state;
    private int frame, reaction;
    private long reactionUntil, lastSync;

    private final Runnable anim = new Runnable() {
        @Override public void run() {
            frame++;
            long now = System.currentTimeMillis();
            if (now - lastSync > 5000) sync();
            if (now > reactionUntil) reaction = PetState.R_NONE;
            draw();
            h.postDelayed(this, 700);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        int pad = dp(16);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad * 2, pad, pad);
        root.setBackgroundColor(SHELL);

        title = text(18, true);
        root.addView(title);

        lcd = new ImageView(this);
        lcd.setAdjustViewBounds(true);
        lcd.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable bezel = new GradientDrawable();
        bezel.setColor(Pet.COLOR_BG);
        bezel.setStroke(dp(4), INK);
        bezel.setCornerRadius(dp(12));
        lcd.setBackground(bezel);
        lcd.setPadding(dp(10), dp(10), dp(10), dp(10));
        lcd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { act(Pet.ACT_POKE); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        root.addView(lcd, lp);

        stats = text(16, false);
        stats.setPadding(0, dp(8), 0, dp(8));
        root.addView(stats);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(actionButton("FEED", Pet.ACT_FEED), weight());
        row.addView(actionButton("PLAY", Pet.ACT_PLAY), weight());
        row.addView(actionButton("CLEAN", Pet.ACT_CLEAN), weight());
        row.addView(actionButton("MEDS", Pet.ACT_MEDS), weight());
        lightBtn = actionButton("LIGHT", Pet.ACT_LIGHT);
        row.addView(lightBtn, weight());
        root.addView(row);

        TextView settings = text(16, true);
        settings.setText("\nSETTINGS");
        root.addView(settings);

        Switch beeps = new Switch(this);
        beeps.setText("Beeps (notifications when it needs you)");
        beeps.setTextColor(INK);
        beeps.setChecked(Pet.beepsOn(this));
        beeps.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton bt, boolean on) {
                Pet.setBeeps(MainActivity.this, on);
                if (on) askPermission();
            }
        });
        root.addView(beeps);

        permBtn = plainButton("Allow notifications");
        permBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askPermission(); }
        });
        root.addView(permBtn);

        bedBtn = plainButton("");
        bedBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { shiftSleep(true); }
        });
        root.addView(bedBtn);
        wakeBtn = plainButton("");
        wakeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { shiftSleep(false); }
        });
        root.addView(wakeBtn);

        speciesBtn = plainButton("");
        speciesBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // cycle Random -> Red panda -> Penguin -> Dragon -> Random
                int n = Pet.nextSpecies(MainActivity.this) + 1;
                if (n >= PetState.SPECIES_COUNT) n = -1;
                Pet.setNextSpecies(MainActivity.this, n);
                draw();
            }
        });
        root.addView(speciesBtn);

        Button reset = plainButton("Start a new egg");
        reset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage("Start again with a new egg? Your current pet will be gone.")
                        .setPositiveButton("New egg", (d, w) -> {
                            PetState old = Pet.current(MainActivity.this);
                            PetState egg = Pet.nextEgg(MainActivity.this, old);
                            Pet.save(MainActivity.this, egg);
                            Pet.tickSoon(MainActivity.this, (PetState.EGG_MINUTES + 1) * 60000L);
                            sync();
                            draw();
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        });
        root.addView(reset);

        TextView help = text(14, false);
        help.setText("\nHOW TO PLAY\n"
                + "• Long-press your home screen → Widgets → Pixel Pet.\n"
                + "• Keep FOOD and JOY hearts up, CLEAN up poop, give MEDS twice when it has a skull.\n"
                + "• At bedtime it falls asleep: tap LIGHT to switch the light off.\n"
                + "• Empty hearts, lights left on and sickness count as care mistakes. Fewer mistakes = a better adult.\n"
                + "• Neglect it for too long and it dies. Tap the screen for a new egg.\n"
                + "• Want a particular animal? Set 'Next egg' below, then 'Start a new egg'.\n"
                + "• Tap the screen any time to give it a pat.");
        root.addView(help);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(SHELL);
        sv.addView(root);
        setContentView(sv);
        if (Build.VERSION.SDK_INT >= 21) getWindow().setStatusBarColor(SHELL);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Pet.schedule(this);
        sync();
        draw();
        h.removeCallbacks(anim);
        h.postDelayed(anim, 700);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(anim);
    }

    private void sync() {
        state = Pet.current(this);
        lastSync = System.currentTimeMillis();
        Pet.drawWidgets(this, state, PetState.R_NONE);
        Pet.updateAlerts(this, state);
    }

    private void act(String action) {
        reaction = Pet.perform(this, action, null);
        reactionUntil = System.currentTimeMillis() + Pet.REACTION_MS;
        state = Pet.load(this);
        lastSync = System.currentTimeMillis();
        draw();
    }

    private void draw() {
        if (state == null) return;
        long now = System.currentTimeMillis();
        BitmapDrawable d = new BitmapDrawable(getResources(),
                Pet.render(Screen.compose(state, frame, reaction)));
        d.setFilterBitmap(false);
        lcd.setImageDrawable(d);
        title.setText(Pet.title(state, now));
        stats.setText(Pet.stats(state));
        lightBtn.setText(state.lightsOn ? "LIGHT" : "DARK");
        bedBtn.setText("Bedtime: " + hhmm(state.bedtime) + "  (tap to change)");
        wakeBtn.setText("Wake up: " + hhmm(state.wakeTime) + "  (tap to change)");
        int ns = Pet.nextSpecies(this);
        speciesBtn.setText("Next egg: " + (ns < 0 ? "Random (never the same twice)" : PetState.speciesLabel(ns))
                + "  (tap to change)");
        permBtn.setVisibility(Pet.canNotify(this) ? View.GONE : View.VISIBLE);
    }

    private void shiftSleep(boolean bed) {
        PetState s = Pet.current(this);
        if (bed) {
            // cycle 20:00 -> 00:30 in 30 minute steps
            int t = s.bedtime + 30;
            if (t >= 24 * 60 + 60 || (t >= 60 && t < 20 * 60)) t = 20 * 60;
            s.bedtime = t % (24 * 60);
        } else {
            // cycle 06:00 -> 10:00
            int t = s.wakeTime + 30;
            if (t > 10 * 60 || t < 6 * 60) t = 6 * 60;
            s.wakeTime = t;
        }
        Pet.save(this, s);
        state = s;
        draw();
    }

    private void askPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !Pet.canNotify(this)) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    private static String hhmm(int m) {
        return String.format(java.util.Locale.UK, "%02d:%02d", (m / 60) % 24, m % 60);
    }

    private TextView text(int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(INK);
        t.setTypeface(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
        return t;
    }

    private Button actionButton(String label, final String action) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(12);
        b.setTextColor(SHELL);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        b.setAllCaps(true);
        b.setPadding(0, 0, 0, 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(INK);
        bg.setCornerRadius(dp(20));
        b.setBackground(bg);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { act(action); }
        });
        return b;
    }

    private Button plainButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(INK);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setBackgroundColor(Color.TRANSPARENT);
        return b;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(44), 1f);
        p.setMargins(dp(3), 0, dp(3), 0);
        return p;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
