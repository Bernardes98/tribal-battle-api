package com.tribalbattle.tribal_battle_api.game.dto;

import java.util.List;
import java.util.UUID;

public final class VillageGroupDtos {

    private VillageGroupDtos() {
    }

    /** Name and colour; villageIds, when sent, replaces the group's villages (only your own count). */
    public record GroupRequest(String name, String color, List<UUID> villageIds) {
    }

    public record GroupResponse(UUID id, String name, String color, List<UUID> villageIds) {
    }

    public record GroupsResponse(List<GroupResponse> groups, List<String> colors, int max) {
    }
}
