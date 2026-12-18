package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.MissionDtos.ClaimMissionRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MissionDtos.MissionsResponse;
import com.tribalbattle.tribal_battle_api.game.service.MissionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game/worlds/{worldId}/missions")
@RequiredArgsConstructor
@Tag(name = "Missions", description = "Daily and weekly missions with resource rewards.")
public class MissionController {

    private final MissionService service;

    @GetMapping
    @Operation(summary = "Today's and this week's missions, with my progress")
    public MissionsResponse missions(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.missions(authorization, worldId);
    }

    @PostMapping("/claim")
    @Operation(summary = "Claim a finished mission's reward into one of my villages")
    public MissionsResponse claim(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestBody ClaimMissionRequest request
    ) {
        return service.claim(authorization, worldId, request);
    }
}
