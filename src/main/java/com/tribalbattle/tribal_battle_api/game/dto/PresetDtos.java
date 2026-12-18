package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class PresetDtos {

    private PresetDtos() {
    }

    public record PresetRequest(String name, @NotNull Map<String, Integer> units) {
    }

    public record PresetResponse(UUID id, String name, Map<String, Integer> units) {
    }

    public record PresetsResponse(List<PresetResponse> presets, int max) {
    }
}
