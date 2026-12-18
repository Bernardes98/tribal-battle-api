package com.tribalbattle.tribal_battle_api.game.rules;

import java.util.Locale;

/**
 * The map is cut into continents of 100 x 100 fields, named by the tens of y and x:
 * K45 holds y 400..499 and x 500..599.
 */
public final class Continent {

    public static final int SIZE = 100;

    private Continent() {
    }

    public static int of(int x, int y) {
        return (y / SIZE) * 10 + (x / SIZE);
    }

    public static String label(int number) {
        return String.format(Locale.ROOT, "K%02d", number);
    }

    public static String labelOf(int x, int y) {
        return label(of(x, y));
    }

    /** Accepts "K45", "k45" or "45"; returns null for anything else. */
    public static Integer parse(String text) {
        if (text == null) {
            return null;
        }
        String clean = text.trim().toUpperCase(Locale.ROOT);
        if (clean.startsWith("K")) {
            clean = clean.substring(1);
        }
        if (!clean.matches("\\d{1,2}")) {
            return null;
        }
        return Integer.parseInt(clean);
    }

    public static int minX(int number) {
        return (number % 10) * SIZE;
    }

    public static int minY(int number) {
        return (number / 10) * SIZE;
    }
}
