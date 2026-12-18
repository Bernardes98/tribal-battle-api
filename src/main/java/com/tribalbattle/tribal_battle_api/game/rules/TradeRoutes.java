package com.tribalbattle.tribal_battle_api.game.rules;

/** How much a trade route can ship right now. */
public final class TradeRoutes {

    public static final int MAX_ROUTES = 20;
    public static final int MIN_INTERVAL_MINUTES = 60;
    public static final int MAX_INTERVAL_MINUTES = 24 * 60;
    public static final long MAX_AMOUNT = 1_000_000;
    /** After a failed run (no resources or merchants), try again this soon instead of waiting a whole interval. */
    public static final int RETRY_MINUTES = 15;

    private TradeRoutes() {
    }

    /**
     * The cargo for one run: each resource up to what the route asks, never dipping below what the
     * village keeps, and no more than the free merchants carry (shrunk evenly when they fall short).
     */
    public static Resources shipment(Resources wanted, Resources stock, Resources keep, int freeMerchants) {
        long wood = Math.max(0, Math.min(wanted.wood(), stock.wood() - keep.wood()));
        long stone = Math.max(0, Math.min(wanted.stone(), stock.stone() - keep.stone()));
        long iron = Math.max(0, Math.min(wanted.iron(), stock.iron() - keep.iron()));
        long total = wood + stone + iron;
        long capacity = (long) Math.max(0, freeMerchants) * MarketRules.CARRY_PER_MERCHANT;
        if (total > capacity) {
            double factor = capacity / (double) total;
            wood = (long) Math.floor(wood * factor);
            stone = (long) Math.floor(stone * factor);
            iron = (long) Math.floor(iron * factor);
        }
        return new Resources(wood, stone, iron);
    }
}
