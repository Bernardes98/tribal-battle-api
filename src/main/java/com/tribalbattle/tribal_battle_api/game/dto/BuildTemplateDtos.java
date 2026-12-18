package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageRefResponse;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public final class BuildTemplateDtos {

    private BuildTemplateDtos() {
    }

    public record StepRequest(@NotNull String building, int level) {
    }

    public record TemplateRequest(@NotNull String name, @NotNull List<StepRequest> steps) {
    }

    /** {@code templateId} null stops the village following a template. */
    public record AssignRequest(UUID templateId) {
    }

    public record StepResponse(String building, String label, int level) {
    }

    public record TemplateResponse(UUID id, String name, List<StepResponse> steps, int villages) {
    }

    /**
     * {@code next} is null when the template is done. {@code blocker} says why the next step waits
     * (QUEUE_FULL, RESOURCES, STORAGE, POPULATION, REQUIREMENTS) or is null.
     */
    public record TemplateVillage(
            VillageRefResponse village,
            UUID templateId,
            StepResponse next,
            String blocker,
            int stepsDone,
            int stepsTotal,
            int queue
    ) {
    }

    public record BuildingOption(String type, String label, int maxLevel) {
    }

    public record TemplatesResponse(
            int maxTemplates,
            int maxSteps,
            List<TemplateResponse> templates,
            List<TemplateVillage> villages,
            List<BuildingOption> buildings
    ) {
    }
}
