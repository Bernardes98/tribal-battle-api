package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class SupportRequestDtos {

    private SupportRequestDtos() {
    }

    public record SupportRequestBody(@Size(max = 200) String note) {
    }

    public record RequestVillage(UUID id, String name, int x, int y) {
    }

    /** An attack coming at the village; its troops stay hidden. */
    public record IncomingAttack(UUID commandId, UUID attackerId, String attackerName, String attackerTribeTag,
                                 String sourceName, int sourceX, int sourceY, Instant arrivesAt, String label) {
    }

    /** Support troops of someone on their way to the village. */
    public record SupportComing(String playerName, Instant arrivesAt, int units) {
    }

    /**
     * @param defenders every unit in the village now: the owner's at home plus the support stationed there
     * @param stationedSupport how many of those units came from other players
     */
    public record SupportRequestResponse(UUID id, UUID playerId, String playerName, RequestVillage village, String note,
                                         Instant createdAt, List<IncomingAttack> attacks, Map<String, Integer> defenders,
                                         int stationedSupport, List<SupportComing> supportComing, boolean mine,
                                         boolean canClose) {
    }

    public record SupportRequestsResponse(boolean inTribe, int maxOpen, List<SupportRequestResponse> requests) {
    }
}
