package com.tribalbattle.tribal_battle_api.game.rules;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * A player's coat of arms: a shield shape, a field colour, a pattern in a second colour and a symbol
 * in a third. Colours are indexes into a fixed palette the client draws.
 */
public record Crest(String shape, int field, String pattern, int accent, String symbol, int symbolColor) {

    public static final int COLORS = 8;
    private static final int BLACK = 4;
    private static final int GOLD = 5;
    private static final int SILVER = 7;
    public static final List<String> SHAPES = List.of("HEATER", "ROUND", "KITE", "BANNER");
    public static final List<String> PATTERNS = List.of("PLAIN", "PER_PALE", "PER_FESS", "CHEVRON", "CROSS", "SALTIRE", "BEND", "CHIEF");
    public static final List<String> SYMBOLS = List.of("NONE", "AXE", "SWORDS", "TOWER", "WOLF", "STAR", "MOUNTAIN", "CROWN", "TREE", "HORN");

    /** Checks every part and normalises names to upper case. */
    public static Crest of(String shape, Integer field, String pattern, Integer accent, String symbol, Integer symbolColor) {
        String s = pick(shape, SHAPES);
        String p = pick(pattern, PATTERNS);
        String y = pick(symbol, SYMBOLS);
        int f = color(field);
        int a = color(accent);
        int c = color(symbolColor);
        if (s == null || p == null || y == null || f < 0 || a < 0 || c < 0) {
            return null;
        }
        return new Crest(s, f, p, a, y, c);
    }

    /** Every player gets a distinct-looking crest before customising it. */
    public static Crest defaultFor(UUID playerId) {
        long h = playerId.getMostSignificantBits() ^ playerId.getLeastSignificantBits();
        int field = (int) Math.floorMod(h, (long) COLORS);
        int accent = (field + 1 + (int) Math.floorMod(h >> 3, (long) (COLORS - 1))) % COLORS;
        return new Crest(SHAPES.get(0), field, PATTERNS.get((int) Math.floorMod(h >> 7, (long) PATTERNS.size())), accent,
                SYMBOLS.get(1 + (int) Math.floorMod(h >> 11, (long) (SYMBOLS.size() - 1))), field == GOLD || field == SILVER ? BLACK : SILVER);
    }

    /** Tribes start with a banner, so they do not look like a player. */
    public static Crest defaultForTribe(UUID tribeId) {
        Crest base = defaultFor(tribeId);
        return new Crest("BANNER", base.field(), base.pattern(), base.accent(), base.symbol(), base.symbolColor());
    }

    public static Crest parseTribe(String stored, UUID tribeId) {
        return stored == null ? defaultForTribe(tribeId) : parse(stored, tribeId);
    }

    /** Reads what {@link #format()} wrote, or the default when missing or broken. */
    public static Crest parse(String stored, UUID playerId) {
        if (stored != null) {
            String[] parts = stored.split(":");
            if (parts.length == 6) {
                try {
                    Crest crest = of(parts[0], Integer.parseInt(parts[1]), parts[2], Integer.parseInt(parts[3]), parts[4],
                            Integer.parseInt(parts[5]));
                    if (crest != null) {
                        return crest;
                    }
                } catch (NumberFormatException ignored) {
                    // fall through to the default
                }
            }
        }
        return defaultFor(playerId);
    }

    public String format() {
        return shape + ":" + field + ":" + pattern + ":" + accent + ":" + symbol + ":" + symbolColor;
    }

    private static String pick(String value, List<String> allowed) {
        if (value == null) {
            return null;
        }
        String upper = value.trim().toUpperCase(Locale.ROOT);
        return allowed.contains(upper) ? upper : null;
    }

    private static int color(Integer value) {
        return value == null || value < 0 || value >= COLORS ? -1 : value;
    }
}
