package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageRefResponse;

import java.util.List;

public final class BalanceDtos {

    private BalanceDtos() {
    }

    public record Amounts(long wood, long stone, long iron) {
    }

    /** One of the player's villages: stock now (counting what is on its way) and after the plan. */
    public record BalanceVillage(VillageRefResponse village, long capacity, int marketLevel, int freeMerchants, Amounts before, Amounts after) {
    }

    public record BalanceTrip(VillageRefResponse from, VillageRefResponse to, long wood, long stone, long iron, int merchants, long travelMillis) {
    }

    /** sent is false for a preview, true once the merchants left. */
    public record BalanceResponse(boolean sent, int carryPerMerchant, List<BalanceVillage> villages, List<BalanceTrip> trips) {
    }
}
