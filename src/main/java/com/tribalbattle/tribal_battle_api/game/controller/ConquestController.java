package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.ConquestDtos.ConquestFeedResponse;
import com.tribalbattle.tribal_battle_api.game.service.ConquestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game/worlds/{worldId}/conquests")
@RequiredArgsConstructor
@Tag(name = "Conquests", description = "The world's latest conquests and a summary of the world.")
public class ConquestController {

    private final ConquestService service;

    @GetMapping
    @Operation(summary = "Latest conquests (all, won by my tribe or lost by my tribe) and the world summary")
    public ConquestFeedResponse feed(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestParam(value = "filter", required = false) String filter
    ) {
        return service.feed(authorization, worldId, filter);
    }
}
