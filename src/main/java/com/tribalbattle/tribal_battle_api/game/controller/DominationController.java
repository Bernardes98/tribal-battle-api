package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.WorldEndDtos.DominationResponse;
import com.tribalbattle.tribal_battle_api.game.service.DominationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Tag(name = "World end", description = "Tribe domination and the end of a world.")
public class DominationController {

    private final DominationService service;

    @GetMapping("/api/v1/game/worlds/{worldId}/domination")
    @Operation(summary = "Share of the players' villages held by each tribe, the leader's timer and the winner")
    public DominationResponse domination(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.domination(authorization, worldId);
    }
}
