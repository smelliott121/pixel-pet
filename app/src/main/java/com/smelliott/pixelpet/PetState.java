package com.smelliott.pixelpet;

import java.util.Random;
import java.util.TimeZone;

/**
 * The whole pet, as plain Java (no Android code) so it can be tested anywhere.
 * Time is simulated minute by minute from the last time we looked, so the pet
 * keeps "living" even when Android doesn't wake the widget.
 */
public class PetState {

    // Life stages
    public static final int EGG = 0, BABY = 1, CHILD = 2, TEEN = 3, ADULT = 4, DEAD = 5;

    // Reactions shown briefly after a button press
    public static final int R_NONE = 0, R_EAT = 1, R_PLAY = 2, R_CLEAN = 3, R_MEDS = 4,
            R_CURED = 5, R_REFUSE = 6, R_LIGHT = 7, R_PET = 8, R_HATCH = 9;

    public static final int MAX_HEARTS = 4;
    public static final int MAX_POOPS = 4;

    // Timings (minutes)
    static final int EGG_MINUTES = 3;
    static final int BABY_UNTIL = 60;            // baby for the first hour
    static final int CHILD_UNTIL = 24 * 60;      // child until day 1
    static final int TEEN_UNTIL = 3 * 24 * 60;   // teen until day 3, then adult
    static final int MISTAKE_GRACE = 15;         // empty heart left this long = care mistake
    static final int LIGHTS_GRACE = 30;          // lights left on while asleep = care mistake
    static final int DIRTY_TO_SICK = 180;        // poop left 3h -> sick
    static final int STARVE_TO_SICK = 240;       // empty tummy 4h -> sick
    static final int STARVE_TO_DEATH = 12 * 60;  // empty tummy 12h (awake time) -> dies
    static final int SICK_TO_DEATH = 24 * 60;    // untreated sickness 24h -> dies
    static final int MEDS_TO_CURE = 2;

    // Sleep window, minutes after midnight (local time)
    public int bedtime = 21 * 60 + 30;  // 21:30
    public int wakeTime = 7 * 60 + 30;  // 07:30

    public int stage = EGG;
    public int form = 0;                // teen: 0 good, 1 scruffy; adult: 0 crowned, 1 plain, 2 scruffy
    public int species = 0;             // 0 red panda, 1 penguin, 2 dragon (random per egg)
    public long laidAt, hatchedAt, lastTick, diedAt;
    public int hunger = MAX_HEARTS, happy = MAX_HEARTS;
    public int weight = 5;
    public int poops = 0;
    public boolean sick = false;
    public int medsGiven = 0;
    public boolean sleeping = false, lightsOn = true;
    public int careMistakes = 0;
    public int generation = 1;
    public String deathCause = "";

    // Internal clocks (minutes)
    int hungerClock, happyClock, poopClock, nextPoop = 120;
    int dirtyMin, starveMin, sadMin, sickMin, lightsMin;
    boolean hungerCounted, happyCounted, lightsCounted;

    private final Random rnd = new Random();

    public static final int SPECIES_COUNT = 3;

    public static PetState newEgg(long now, int generation) {
        return newEgg(now, generation, -1, -1);
    }

    /**
     * @param previousSpecies species of the last pet (never repeated when picking at random), or -1
     * @param choice a species the player picked, or -1 for random
     */
    public static PetState newEgg(long now, int generation, int previousSpecies, int choice) {
        PetState p = new PetState();
        p.laidAt = now;
        p.lastTick = now;
        p.generation = generation;
        if (choice >= 0 && choice < SPECIES_COUNT) {
            p.species = choice;
        } else {
            Random r = new Random();
            if (previousSpecies >= 0 && previousSpecies < SPECIES_COUNT) {
                // pick one of the other species
                p.species = (previousSpecies + 1 + r.nextInt(SPECIES_COUNT - 1)) % SPECIES_COUNT;
            } else {
                p.species = r.nextInt(SPECIES_COUNT);
            }
        }
        return p;
    }

    public static String speciesLabel(int species) {
        switch (species) {
            case 0: return "Red panda";
            case 1: return "Penguin";
            case 2: return "Dragon";
            default: return "Random";
        }
    }

    // ---------------------------------------------------------------- time

    /** Bring the pet up to date. Returns true if something visible changed. */
    public boolean simulate(long now, TimeZone tz) {
        if (now <= lastTick) return false;
        long minutes = (now - lastTick) / 60000L;
        if (minutes <= 0) return false;
        // Cap catch-up at 30 days so a long-forgotten pet doesn't loop forever
        long start = Math.max(lastTick, now - 30L * 24 * 60 * 60000L);
        String before = signature();
        long t = start;
        for (long i = 0; i < Math.min(minutes, 30L * 24 * 60); i++) {
            t += 60000L;
            step(t, tz);
            if (stage == DEAD) break;
        }
        lastTick = lastTick + minutes * 60000L;
        return !before.equals(signature());
    }

    private String signature() {
        return stage + "," + form + "," + hunger + "," + happy + "," + poops + "," + sick + ","
                + sleeping + "," + lightsOn;
    }

    boolean isNight(long t, TimeZone tz) {
        int mod = (int) (((t + tz.getOffset(t)) / 60000L) % 1440L);
        if (mod < 0) mod += 1440;
        if (bedtime > wakeTime) return mod >= bedtime || mod < wakeTime;
        return mod >= bedtime && mod < wakeTime;
    }

    private void step(long t, TimeZone tz) {
        if (stage == DEAD) return;

        if (stage == EGG) {
            if (t - laidAt >= EGG_MINUTES * 60000L) hatch(t);
            return;
        }

        long age = (t - hatchedAt) / 60000L;
        evolve(age);

        // Sleep (babies are too young to have a bedtime)
        boolean night = stage != BABY && isNight(t, tz);
        if (night && !sleeping) {
            sleeping = true;
        } else if (!night && sleeping) {
            sleeping = false;
            lightsOn = true;
            lightsMin = 0;
            lightsCounted = false;
        }

        if (sleeping) {
            if (lightsOn) {
                lightsMin++;
                if (lightsMin >= LIGHTS_GRACE && !lightsCounted) {
                    careMistakes++;
                    lightsCounted = true;
                }
            }
        } else {
            hungerClock++;
            if (hungerClock >= hungerRate()) {
                hungerClock = 0;
                if (hunger > 0) hunger--;
            }
            happyClock++;
            if (happyClock >= (sick ? happyRate() / 2 : happyRate())) {
                happyClock = 0;
                if (happy > 0) happy--;
            }
            poopClock++;
            if (poopClock >= nextPoop) {
                poopClock = 0;
                nextPoop = poopRate() + rnd.nextInt(poopRate() / 2 + 1) - poopRate() / 4;
                if (poops < MAX_POOPS) poops++;
            }

            if (hunger == 0) {
                starveMin++;
                if (starveMin >= MISTAKE_GRACE && !hungerCounted) {
                    careMistakes++;
                    hungerCounted = true;
                }
            }
            if (happy == 0) {
                sadMin++;
                if (sadMin >= MISTAKE_GRACE && !happyCounted) {
                    careMistakes++;
                    happyCounted = true;
                }
            }
        }

        if (poops > 0) dirtyMin++;

        if (!sick && (dirtyMin >= DIRTY_TO_SICK || starveMin >= STARVE_TO_SICK)) {
            sick = true;
            medsGiven = 0;
            sickMin = 0;
            dirtyMin = 0;
        }
        if (sick) sickMin++;

        if (starveMin >= STARVE_TO_DEATH) die(t, "starved");
        else if (sick && sickMin >= SICK_TO_DEATH) die(t, "got too sick");
    }

    private void hatch(long t) {
        stage = BABY;
        hatchedAt = t;
        hunger = 2;
        happy = 2;
        weight = 5;
        hungerClock = happyClock = poopClock = 0;
        nextPoop = poopRate();
    }

    private void evolve(long age) {
        if (stage == BABY && age >= BABY_UNTIL) {
            stage = CHILD;
            form = 0;
            weight = Math.max(weight, 10);
        } else if (stage == CHILD && age >= CHILD_UNTIL) {
            stage = TEEN;
            form = careMistakes <= 2 ? 0 : 1;
            weight = Math.max(weight, 20);
        } else if (stage == TEEN && age >= TEEN_UNTIL) {
            stage = ADULT;
            form = careMistakes <= 2 ? 0 : (careMistakes <= 6 ? 1 : 2);
            weight = Math.max(weight, 30);
        }
    }

    private void die(long t, String cause) {
        stage = DEAD;
        diedAt = t;
        deathCause = cause;
        sleeping = false;
        lightsOn = true;
        poops = 0;
    }

    int hungerRate() {
        switch (stage) {
            case BABY: return 15;
            case CHILD: return 45;
            case TEEN: return 60;
            default: return 75;
        }
    }

    int happyRate() {
        switch (stage) {
            case BABY: return 20;
            case CHILD: return 50;
            case TEEN: return 70;
            default: return 80;
        }
    }

    int poopRate() {
        switch (stage) {
            case BABY: return 40;
            case CHILD: return 120;
            case TEEN: return 150;
            default: return 180;
        }
    }

    // ------------------------------------------------------------- actions

    private boolean busy() {
        return stage == DEAD || stage == EGG;
    }

    public int feed() {
        if (busy()) return R_NONE;
        if (sleeping) return lightsOn ? R_REFUSE : R_NONE;
        if (hunger >= MAX_HEARTS) return R_REFUSE;
        hunger++;
        weight++;
        hungerClock = 0;
        starveMin = 0;
        hungerCounted = false;
        return R_EAT;
    }

    public int play() {
        if (busy()) return R_NONE;
        if (sleeping) return lightsOn ? R_REFUSE : R_NONE;
        if (sick) return R_REFUSE;
        if (happy < MAX_HEARTS) happy++;
        weight = Math.max(minWeight(), weight - 1);
        happyClock = 0;
        sadMin = 0;
        happyCounted = false;
        return R_PLAY;
    }

    public int clean() {
        if (busy()) return R_NONE;
        poops = 0;
        dirtyMin = 0;
        poopClock = 0;
        return R_CLEAN;
    }

    public int medicine() {
        if (busy()) return R_NONE;
        if (!sick) return R_REFUSE;
        medsGiven++;
        if (medsGiven >= MEDS_TO_CURE) {
            sick = false;
            medsGiven = 0;
            sickMin = 0;
            starveMin = Math.min(starveMin, MISTAKE_GRACE);
            return R_CURED;
        }
        return R_MEDS;
    }

    public int light() {
        if (busy()) return R_NONE;
        lightsOn = !lightsOn;
        if (!lightsOn) lightsMin = 0;
        return R_LIGHT;
    }

    /** Tap on the screen: give it a pat, or start a new egg if it has died. */
    public int poke() {
        if (stage == DEAD) return R_HATCH;   // caller resets
        if (stage == EGG || sleeping) return R_NONE;
        return R_PET;
    }

    int minWeight() {
        switch (stage) {
            case BABY: return 5;
            case CHILD: return 10;
            case TEEN: return 20;
            default: return 30;
        }
    }

    // --------------------------------------------------------------- views

    public boolean needsAttention() {
        if (stage == DEAD || stage == EGG) return false;
        return hunger == 0 || happy == 0 || sick || (sleeping && lightsOn);
    }

    public String attentionReason() {
        if (sick) return "is sick and needs medicine";
        if (hunger == 0) return "is hungry";
        if (happy == 0) return "is bored and wants to play";
        if (sleeping && lightsOn) return "is sleepy, turn the light off";
        return "";
    }

    public long ageMinutes(long now) {
        if (stage == EGG) return 0;
        long end = stage == DEAD ? diedAt : now;
        return Math.max(0, (end - hatchedAt) / 60000L);
    }

    public String speciesName() {
        switch (species) {
            case 1: return "PENGUIN";
            case 2: return "DRAGON";
            default: return "RED PANDA";
        }
    }

    public String stageName() {
        switch (stage) {
            case EGG: return "EGG";
            case BABY: return "BABY " + speciesName();
            case CHILD: return speciesName() + " KID";
            case TEEN: return (form == 0 ? "" : "SCRUFFY ") + speciesName();
            case ADULT: return (form == 0 ? "KING " : (form == 2 ? "SCRUFFY " : "")) + speciesName();
            default: return "R.I.P.";
        }
    }

    public boolean scruffy() {
        return (stage == TEEN && form == 1) || (stage == ADULT && form == 2);
    }

    public boolean crowned() {
        return stage == ADULT && form == 0;
    }

    // ------------------------------------------------------- save / load

    public String serialize() {
        StringBuilder b = new StringBuilder();
        put(b, "v", 1); put(b, "stage", stage); put(b, "form", form); put(b, "species", species);
        put(b, "laid", laidAt); put(b, "hatched", hatchedAt); put(b, "tick", lastTick);
        put(b, "died", diedAt); put(b, "hunger", hunger); put(b, "happy", happy);
        put(b, "weight", weight); put(b, "poops", poops); put(b, "sick", sick ? 1 : 0);
        put(b, "meds", medsGiven); put(b, "sleeping", sleeping ? 1 : 0);
        put(b, "lights", lightsOn ? 1 : 0); put(b, "mistakes", careMistakes);
        put(b, "gen", generation); put(b, "hc", hungerClock); put(b, "jc", happyClock);
        put(b, "pc", poopClock); put(b, "np", nextPoop); put(b, "dm", dirtyMin);
        put(b, "sm", starveMin); put(b, "sad", sadMin); put(b, "sk", sickMin);
        put(b, "lm", lightsMin); put(b, "hcd", hungerCounted ? 1 : 0);
        put(b, "jcd", happyCounted ? 1 : 0); put(b, "lcd", lightsCounted ? 1 : 0);
        put(b, "bed", bedtime); put(b, "wake", wakeTime);
        b.append("cause=").append(deathCause.replace(";", ","));
        return b.toString();
    }

    private static void put(StringBuilder b, String k, long v) {
        b.append(k).append('=').append(v).append(';');
    }

    public static PetState parse(String s, long now) {
        if (s == null || s.isEmpty()) return newEgg(now, 1);
        PetState p = new PetState();
        try {
            java.util.HashMap<String, String> m = new java.util.HashMap<>();
            for (String part : s.split(";")) {
                int eq = part.indexOf('=');
                if (eq > 0) m.put(part.substring(0, eq), part.substring(eq + 1));
            }
            p.stage = i(m, "stage"); p.form = i(m, "form"); p.species = i(m, "species");
            p.laidAt = l(m, "laid"); p.hatchedAt = l(m, "hatched"); p.lastTick = l(m, "tick");
            p.diedAt = l(m, "died"); p.hunger = i(m, "hunger"); p.happy = i(m, "happy");
            p.weight = i(m, "weight"); p.poops = i(m, "poops"); p.sick = i(m, "sick") == 1;
            p.medsGiven = i(m, "meds"); p.sleeping = i(m, "sleeping") == 1;
            p.lightsOn = i(m, "lights") == 1; p.careMistakes = i(m, "mistakes");
            p.generation = Math.max(1, i(m, "gen")); p.hungerClock = i(m, "hc");
            p.happyClock = i(m, "jc"); p.poopClock = i(m, "pc"); p.nextPoop = Math.max(10, i(m, "np"));
            p.dirtyMin = i(m, "dm"); p.starveMin = i(m, "sm"); p.sadMin = i(m, "sad");
            p.sickMin = i(m, "sk"); p.lightsMin = i(m, "lm"); p.hungerCounted = i(m, "hcd") == 1;
            p.happyCounted = i(m, "jcd") == 1; p.lightsCounted = i(m, "lcd") == 1;
            if (m.containsKey("bed")) p.bedtime = i(m, "bed");
            if (m.containsKey("wake")) p.wakeTime = i(m, "wake");
            p.deathCause = m.containsKey("cause") ? m.get("cause") : "";
            if (p.lastTick <= 0) p.lastTick = now;
            return p;
        } catch (RuntimeException e) {
            return newEgg(now, 1);
        }
    }

    private static int i(java.util.Map<String, String> m, String k) {
        String v = m.get(k);
        return v == null ? 0 : Integer.parseInt(v);
    }

    private static long l(java.util.Map<String, String> m, String k) {
        String v = m.get(k);
        return v == null ? 0 : Long.parseLong(v);
    }
}
