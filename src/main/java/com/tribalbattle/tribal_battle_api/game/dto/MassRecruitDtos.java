package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public final class MassRecruitDtos {

    private MassRecruitDtos() {
    }

    /** Every village of yours in this world, with its recruitment options and queues. */
    public record MassRecruitState(List<VillageResponse> villages) {
    }

    public record MassRecruitOrder(
            @NotNull UUID villageId,
            @NotBlank String unit,
            @NotNull @Min(1) @Max(10_000) Integer amount
    ) {
    }

    public record MassRecruitRequest(@NotEmpty @Size(max = 300) List<@Valid MassRecruitOrder> orders) {
    }

    /** One line of the result: queued, or why not (each order stands on its own). */
    public record MassRecruitLine(UUID villageId, String villageName, String unit, int amount, boolean ok, String code, String message) {
    }

    public record MassRecruitResult(int queued, int failed, List<MassRecruitLine> lines, MassRecruitState state) {
    }
}
