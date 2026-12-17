package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.DailyRewardResponse;
import com.tribalbattle.tribal_battle_api.game.service.DailyRewardService;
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
@Tag(name = "Daily reward", description = "One chest a day, better with every day in a row.")
public class DailyRewardController {

    private final DailyRewardService service;

    @GetMapping("/api/v1/game/worlds/{worldId}/daily")
    @Operation(summary = "Today's chest and the week of chests")
    public DailyRewardResponse state(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.state(authorization, worldId);
    }

    @PostMapping("/api/v1/game/villages/{villageId}/daily/claim")
    @Operation(summary = "Open today's chest into this village")
    public DailyRewardResponse claim(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId
    ) {
        return service.claim(authorization, villageId);
    }
}
