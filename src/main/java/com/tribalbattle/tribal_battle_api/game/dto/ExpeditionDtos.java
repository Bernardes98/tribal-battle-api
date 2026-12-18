package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;

import java.time.Instant;
import java.util.List;

public final class ExpeditionDtos {

    private ExpeditionDtos() {
    }

    public record ExpeditionOfferResponse(
            int slot,
            String site,
            String siteLabel,
            String lengthLabel,
            long durationSeconds,
            ResourceAmounts reward
    ) {
    }

    public record ExpeditionActiveResponse(
            int slot,
            String siteLabel,
            String lengthLabel,
            Instant startedAt,
            Instant endsAt,
            boolean ready,
            ResourceAmounts reward
    ) {
    }

    public record ExpeditionsResponse(
            /** The three offers; while one is out these are still the same round's offers. */
            List<ExpeditionOfferResponse> offers,
            /** The expedition out now, or null. */
            ExpeditionActiveResponse active
    ) {
    }
}
