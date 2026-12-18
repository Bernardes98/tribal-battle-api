package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.ContinentDtos.ContinentsResponse;
import com.tribalbattle.tribal_battle_api.game.service.ContinentService;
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
@Tag(name = "Continents", description = "The map's 100 x 100 continents and the tribes that hold them.")
public class ContinentController {

    private final ContinentService service;

    @GetMapping("/worlds/{worldId}/continents")
    @Operation(summary = "Every continent with villages: totals, top tribes and top player")
    public ContinentsResponse continents(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.continents(authorization, worldId);
    }
}
