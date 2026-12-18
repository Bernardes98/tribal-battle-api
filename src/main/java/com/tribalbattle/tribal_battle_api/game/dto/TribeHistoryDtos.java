package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class TribeHistoryDtos {

    private TribeHistoryDtos() {
    }

    public record TribeEventResponse(UUID id, String kind, String text, UUID playerId, Integer x, Integer y, Instant at) {
    }

    /** {@code counts} holds how many lines each filter has among the latest ones, for the chips. */
    public record TribeHistoryResponse(String filter, List<TribeEventResponse> events, Map<String, Long> counts) {
    }
}
