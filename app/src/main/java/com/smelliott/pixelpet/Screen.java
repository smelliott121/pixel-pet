package com.smelliott.pixelpet;

/** Builds the LCD as a grid of pixels. Plain Java so it can be previewed off-device. */
final class Screen {
    static final int W = 48, H = 28;

    final boolean[][] px = new boolean[H][W];
    boolean dark;   // lights off

    static Screen compose(PetState p, int frame, int reaction) {
        Screen s = new Screen();
        boolean f1 = frame % 2 == 1;

        if (!p.lightsOn && p.stage != PetState.DEAD) {
            s.dark = true;
            if (p.sleeping) s.zzz(f1);
            return s;
        }

        if (p.stage == PetState.DEAD) {
            s.draw(Sprites.GRAVE, 18, 12, false, false);
            s.draw(Sprites.GHOST, 4, f1 ? 1 : 3, false, false);
            return s;
        }

        if (p.stage == PetState.EGG) {
            s.draw(Sprites.EGG, f1 ? 17 : 16, 12, false, false);
            return s;
        }

        String[] pet = Sprites.pet(p);
        int x = 16, y = 12;
        boolean mirror = false;
        boolean eyesClosed = p.sleeping;

        switch (reaction) {
            case PetState.R_EAT:
                x = 20;
                s.draw(f1 ? Sprites.FOOD_BITTEN : Sprites.FOOD, 11, 22, false, false);
                break;
            case PetState.R_PLAY:
                y = f1 ? 12 : 8;
                s.draw(Sprites.NOTE, f1 ? 9 : 7, f1 ? 2 : 4, false, false);
                s.draw(Sprites.NOTE, f1 ? 37 : 39, f1 ? 4 : 2, false, false);
                break;
            case PetState.R_MEDS:
                x = 20;
                s.draw(Sprites.SYRINGE, f1 ? 9 : 6, 19, false, false);
                break;
            case PetState.R_CURED:
            case PetState.R_CLEAN:
                s.draw(Sprites.SPARKLE, f1 ? 6 : 10, f1 ? 5 : 15, false, false);
                s.draw(Sprites.SPARKLE, f1 ? 38 : 40, f1 ? 18 : 8, false, false);
                s.draw(Sprites.SPARKLE, f1 ? 26 : 20, f1 ? 2 : 4, false, false);
                break;
            case PetState.R_REFUSE:
                x = f1 ? 18 : 14;
                mirror = f1;
                s.draw(Sprites.CROSS, 5, 4, false, false);
                break;
            case PetState.R_PET:
                s.draw(Sprites.HEART, 22, f1 ? 2 : 4, false, false);
                break;
            default:
                if (!p.sleeping) {
                    // idle walk: shuffle left/right like the original
                    x = f1 ? 19 : 13;
                    mirror = f1;
                    if (p.sick || p.happy == 0) x = f1 ? 17 : 15;   // listless
                }
        }

        s.draw(pet, x, y, mirror, eyesClosed);
        int top = topRow(pet);
        if (p.crowned() && top >= 3) {
            s.draw(Sprites.CROWN, x + 4, y + top - 3, false, false);
        } else if (p.crowned()) {
            s.draw(Sprites.CROWN, 3, 1, false, false);   // no headroom: crown badge in the corner
        }
        if (p.scruffy() && !p.sleeping) {
            // flies buzzing round a neglected pet
            s.set(x + (f1 ? 1 : 14), y + top - 2);
            s.set(x + (f1 ? 15 : 0), y + top + 2);
            s.set(x + (f1 ? -2 : 17), y + top + 6);
        }

        // Poop piles (cleaned ones vanish straight away)
        if (reaction != PetState.R_CLEAN) {
            int[][] spots = {{37, 23}, {43, 23}, {37, 17}, {43, 17}};
            for (int i = 0; i < p.poops && i < spots.length; i++) {
                s.draw(Sprites.POOP, spots[i][0], spots[i][1], false, false);
                if (i + 2 < p.poops) continue;   // pile above: no stink lines
                int sx = spots[i][0] + (f1 ? 1 : 3);
                s.set(sx, spots[i][1] - 2);
                s.set(sx, spots[i][1] - 3);
            }
        }

        if (p.sick) s.draw(Sprites.SKULL, 1, 1, false, false);
        if (p.sleeping) s.zzz(f1);
        if (p.needsAttention() && reaction == PetState.R_NONE && f1) {
            s.draw(Sprites.BANG, 46, 1, false, false);
        }
        return s;
    }

    static int topRow(String[] sprite) {
        for (int r = 0; r < sprite.length; r++) {
            if (sprite[r].indexOf('#') >= 0 || sprite[r].indexOf('o') >= 0) return r;
        }
        return 0;
    }

    private void zzz(boolean f1) {
        draw(Sprites.ZED, f1 ? 36 : 39, f1 ? 6 : 2, false, false);
        draw(Sprites.ZED, f1 ? 41 : 34, f1 ? 1 : 7, false, false);
    }

    void draw(String[] sprite, int x, int y, boolean mirror, boolean eyesClosed) {
        for (int r = 0; r < sprite.length; r++) {
            String row = sprite[r];
            int w = row.length();
            for (int c = 0; c < w; c++) {
                char ch = row.charAt(mirror ? w - 1 - c : c);
                boolean on = ch == '#';
                if (ch == 'o') {
                    if (!eyesClosed) {
                        on = true;
                    } else {
                        // keep only the bottom row of each eye -> a closed-eye line
                        boolean below = r + 1 < sprite.length
                                && sprite[r + 1].charAt(mirror ? w - 1 - c : c) == 'o';
                        on = !below;
                    }
                }
                if (on) set(x + c, y + r);
            }
        }
    }

    void set(int x, int y) {
        if (x >= 0 && x < W && y >= 0 && y < H) px[y][x] = true;
    }
}
