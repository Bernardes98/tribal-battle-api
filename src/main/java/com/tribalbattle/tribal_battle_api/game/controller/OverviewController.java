package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.OverviewDtos.OverviewResponse;
import com.tribalbattle.tribal_battle_api.game.service.OverviewService;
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
@RequestMapping("/api/v1/game/worlds/{worldId}/overview")
@RequiredArgsConstructor
@Tag(name = "Overview", description = "Every village of the player in one table.")
public class OverviewController {

    private final OverviewService service;

    @GetMapping
    @Operation(summary = "Resources, troops, queues and incoming attacks of every own village")
    public OverviewResponse overview(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.overview(authorization, worldId);
    }
}
