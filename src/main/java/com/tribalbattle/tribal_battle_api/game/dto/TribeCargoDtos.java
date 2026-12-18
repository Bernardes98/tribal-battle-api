package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public final class TribeCargoDtos {

    private TribeCargoDtos() {
    }

    public record CargoRequest(@NotBlank @Size(max = 30) String name, List<String> permissions) {
    }

    /** {@code cargoId} null takes the member's cargo away. */
    public record AssignCargoRequest(UUID cargoId) {
    }

    public record PermissionInfo(String key, String label) {
    }

    public record CargoResponse(UUID id, String name, List<String> permissions, int members) {
    }

    public record CargosResponse(UUID tribeId, List<CargoResponse> cargos, List<PermissionInfo> catalog,
                                 /** Only the founder creates cargos and hands them out. */
                                 boolean canEdit, int max) {
    }
}
