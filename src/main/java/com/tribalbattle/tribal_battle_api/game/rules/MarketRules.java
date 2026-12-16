package com.tribalbattle.tribal_battle_api.game.rules;

/**
 * Merchants carry resources between villages.
 */
public final class MarketRules {

    public static final int CARRY_PER_MERCHANT = 1000;
    public static final int MINUTES_PER_FIELD = 6;
    /** Offers must ask between half and twice what they give. */
    public static final double MIN_RATIO = 0.5;
    public static final double MAX_RATIO = 2.0;
    public static final int MAX_OFFERS_PER_VILLAGE = 10;

    private MarketRules() {
    }

    public static int merchants(int marketLevel) {
        if (marketLevel <= 0) {
            return 0;
        }
        return (int) Math.round(2 * Math.pow(1.15, marketLevel - 1));
    }

    public static int merchantsFor(long amount) {
        return (int) Math.ceil(amount / (double) CARRY_PER_MERCHANT);
    }

    public static long travelMillis(double distance, double unitSpeed) {
        return Math.max(1000, Math.round(distance * MINUTES_PER_FIELD * 60_000 / unitSpeed));
    }
}
