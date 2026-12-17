package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageRefResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Market payloads: merchants, transports and trade offers.
 */
public final class MarketDtos {

    private MarketDtos() {
    }

    public record SendResourcesRequest(
            @NotNull UUID targetVillageId,
            @Min(0) long wood,
            @Min(0) long stone,
            @Min(0) long iron,
            /** Gold coins; only to the sender's own villages. */
            @Min(0) Integer coins
    ) {
    }

    public record CreateOfferRequest(
            @NotBlank String offerResource,
            @NotNull @Min(1) @Max(1_000_000) Long offerAmount,
            @NotBlank String wantResource,
            @NotNull @Min(1) @Max(1_000_000) Long wantAmount
    ) {
    }

    public record TransportResponse(
            UUID id,
            /** OUTBOUND, RETURNING or INCOMING (seen from the viewing village). */
            String direction,
            VillageRefResponse origin,
            VillageRefResponse target,
            long wood,
            long stone,
            long iron,
            int coins,
            int merchants,
            boolean trade,
            Instant sentAt,
            Instant arrivesAt
    ) {
    }

    public record OfferResponse(
            UUID id,
            VillageRefResponse village,
            String offerResource,
            long offerAmount,
            String wantResource,
            long wantAmount,
            int merchants,
            /** Fields from the viewing village; null for own offers. */
            Double distance,
            /** One-way merchant travel time from the viewing village. */
            Long travelMillis,
            Instant createdAt
    ) {
    }

    public record MarketResponse(
            int marketLevel,
            int merchantsTotal,
            int merchantsAvailable,
            int carryPerMerchant,
            double minRatio,
            double maxRatio,
            int maxOffers,
            int coins,
            int merchantsPerCoin,
            List<TransportResponse> transports,
            List<OfferResponse> myOffers
    ) {
    }

    public record MarketPreviewResponse(
            VillageRefResponse target,
            double distance,
            long travelMillis
    ) {
    }
}
