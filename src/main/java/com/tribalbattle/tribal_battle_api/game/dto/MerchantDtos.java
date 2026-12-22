package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;
import java.util.List;

/** The travelling merchant: when he is in the world and what he trades. */
public final class MerchantDtos {

    private MerchantDtos() {
    }

    /** {@code resource} is WOOD, STONE or IRON. */
    public record Goods(String resource, long amount) {
    }

    public record Offer(int index, Goods give, Goods get, double rate, int stockLeft, int stockTotal, boolean taken, boolean affordable) {
    }

    /** {@code present} false: only {@code nextVisitAt} matters. */
    public record MerchantResponse(boolean enabled, boolean present, String name, Instant leavesAt, Instant nextVisitAt, List<Offer> offers) {
    }
}
