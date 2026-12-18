package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.WeeklyAwardDtos.ClaimAwardRequest;
import com.tribalbattle.tribal_battle_api.game.dto.WeeklyAwardDtos.WeeklyAwardsResponse;
import com.tribalbattle.tribal_battle_api.game.service.WeeklyAwardService;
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
@RequestMapping("/api/v1/game/worlds/{worldId}/weekly-awards")
@RequiredArgsConstructor
@Tag(name = "Weekly awards", description = "Prizes for the podium of each week's feat rankings.")
public class WeeklyAwardController {

    private final WeeklyAwardService service;

    @GetMapping
    @Operation(summary = "Your prizes to claim, last week's podium and when the next one is decided")
    public WeeklyAwardsResponse awards(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.awards(authorization, worldId);
    }

    @PostMapping("/{awardId}/claim")
    @Operation(summary = "Claim a prize into one of your villages (up to its warehouse)")
    public WeeklyAwardsResponse claim(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID awardId,
            @RequestBody ClaimAwardRequest request
    ) {
        return service.claim(authorization, worldId, awardId, request == null ? null : request.villageId());
    }
}
