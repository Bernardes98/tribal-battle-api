package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.WelcomeDtos.WelcomeResponse;
import com.tribalbattle.tribal_battle_api.game.service.WelcomeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Tag(name = "Welcome", description = "What to do now, for a player coming back after a while away.")
public class WelcomeController {

    private final WelcomeService service;

    @PostMapping("/api/v1/game/worlds/{worldId}/visit")
    @Operation(summary = "Record a visit; after 24 hours away, also returns what happened and what to do now")
    public WelcomeResponse visit(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                 @PathVariable UUID worldId) {
        return service.visit(authorization, worldId);
    }
}
