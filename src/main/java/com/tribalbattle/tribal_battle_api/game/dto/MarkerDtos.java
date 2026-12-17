package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public final class MarkerDtos {

    private MarkerDtos() {
    }

    /** Colour a player (targetType PLAYER) or a tribe (TRIBE); shared marks are seen by your tribe. */
    public record MarkRequest(@NotBlank String targetType, @NotNull UUID targetId, @NotBlank String color, boolean shared) {
    }

    public record FavoriteRequest(@Size(max = 80) String note) {
    }

    public record MarkResponse(
            String targetType,
            UUID targetId,
            /** Player name, or "[TAG] Name" for a tribe. */
            String targetName,
            String color,
            boolean shared,
            /** False for a mark a tribe mate shared. */
            boolean mine,
            String authorName
    ) {
    }

    public record FavoriteResponse(UUID villageId, String name, int x, int y, UUID playerId, String playerName, String note) {
    }

    public record MarkersResponse(List<String> colors, int maxMarks, int maxFavorites, List<MarkResponse> marks, List<FavoriteResponse> favorites) {
    }
}
