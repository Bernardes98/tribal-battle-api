package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.ExpeditionDtos.ExpeditionsResponse;
import com.tribalbattle.tribal_battle_api.game.service.ExpeditionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Tag(name = "Expeditions", description = "Villagers gather resources: one expedition out at a time.")
public class ExpeditionController {

    private final ExpeditionService service;

    @GetMapping("/api/v1/game/worlds/{worldId}/expeditions")
    @Operation(summary = "The three offers and the expedition out now")
    public ExpeditionsResponse state(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.state(authorization, worldId);
    }

    @PostMapping("/api/v1/game/worlds/{worldId}/expeditions/{slot}/start")
    @Operation(summary = "Send out one of the offers (0 short, 1 medium, 2 long)")
    public ExpeditionsResponse start(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable int slot
    ) {
        return service.start(authorization, worldId, slot);
    }

    @PostMapping("/api/v1/game/villages/{villageId}/expeditions/collect")
    @Operation(summary = "Collect the returned expedition into this village")
    public ExpeditionsResponse collect(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId
    ) {
        return service.collect(authorization, villageId);
    }
}
