package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.PoliticalDtos.PoliticalResponse;
import com.tribalbattle.tribal_battle_api.game.service.PoliticalService;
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
@Tag(name = "Political map", description = "Which tribe holds which part of the map.")
public class PoliticalController {

    private final PoliticalService service;

    @GetMapping("/worlds/{worldId}/political")
    @Operation(summary = "Every player village with its tribe, and the tribes by points, for the political map")
    public PoliticalResponse political(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.political(authorization, worldId);
    }
}
