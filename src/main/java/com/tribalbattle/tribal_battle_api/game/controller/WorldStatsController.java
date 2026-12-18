package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.WorldStatsDtos.WorldStatsResponse;
import com.tribalbattle.tribal_battle_api.game.service.WorldStatsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "World statistics", description = "Size, growth, conquerors and continents of a world.")
public class WorldStatsController {

    private final WorldStatsService service;

    @GetMapping("/worlds/{worldId}/stats")
    @Operation(summary = "Statistics of the whole world (players of the world only)")
    public WorldStatsResponse stats(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                    @PathVariable UUID worldId) {
        return service.stats(authorization, worldId);
    }
}
