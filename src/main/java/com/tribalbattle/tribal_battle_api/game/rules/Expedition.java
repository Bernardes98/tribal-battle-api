package com.tribalbattle.tribal_battle_api.game.rules;

import java.time.Duration;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * Expeditions: villagers go out gathering and come back with resources. There are always three
 * offers (short, medium, long); one can be out at a time, and collecting it brings three new
 * offers. Rewards grow with the player's points so they stay worth it later in the game.
 */
public final class Expedition {

    private Expedition() {
    }

    /** The flavour of an offer: where they go decides which resource comes back the most. */
    public enum Site {
        FOREST("Bosque dos lenhadores", 60, 20, 20),
        QUARRY("Pedreira abandonada", 20, 60, 20),
        MINE("Mina esquecida", 20, 20, 60),
        CARAVAN("Caravana de mercadores", 34, 33, 33);

        private final String label;
        private final int wood;
        private final int stone;
        private final int iron;

        Site(String label, int wood, int stone, int iron) {
            this.label = label;
            this.wood = wood;
            this.stone = stone;
            this.iron = iron;
        }

        public String label() {
            return label;
        }
    }

    public record Length(String label, Duration duration, long baseTotal) {
    }

    /** Short, medium and long, in this order: the slot of an offer. */
    public static final List<Length> LENGTHS = List.of(
            new Length("Curta", Duration.ofMinutes(30), 450),
            new Length("Média", Duration.ofHours(2), 1500),
            new Length("Longa", Duration.ofHours(6), 3600));

    public record Offer(int slot, Site site, Length length, Resources reward) {
    }

    /** Points over this do not grow the rewards any more. */
    public static final int POINTS_CAP = 20_000;

    /** 1x for a new player, up to 9x at {@link #POINTS_CAP} points. */
    public static double multiplier(long points) {
        return 1 + Math.min(Math.max(points, 0), POINTS_CAP) / 2500.0;
    }

    /** The three offers of a round; the same player and round always get the same offers. */
    public static List<Offer> offers(UUID playerId, int round, long points) {
        Random random = new Random(playerId.getMostSignificantBits() * 31 + playerId.getLeastSignificantBits() + round * 7919L);
        double multiplier = multiplier(points);
        return IntStream.range(0, LENGTHS.size()).mapToObj(slot -> {
            Site site = Site.values()[random.nextInt(Site.values().length)];
            Length length = LENGTHS.get(slot);
            // A little luck: 90% to 110% of the usual haul.
            double luck = 0.9 + random.nextInt(21) / 100.0;
            long total = Math.round(length.baseTotal() * multiplier * luck);
            Resources reward = new Resources(
                    round10(total * site.wood / 100.0),
                    round10(total * site.stone / 100.0),
                    round10(total * site.iron / 100.0));
            return new Offer(slot, site, length, reward);
        }).toList();
    }

    private static long round10(double value) {
        return Math.round(value / 10.0) * 10;
    }
}
