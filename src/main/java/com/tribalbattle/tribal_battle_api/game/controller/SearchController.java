package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.SearchDtos.SearchResponse;
import com.tribalbattle.tribal_battle_api.game.service.SearchService;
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
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Search", description = "One search box for players, tribes and villages.")
public class SearchController {

    private final SearchService service;

    @GetMapping("/worlds/{worldId}/search")
    @Operation(summary = "Players, tribes and villages by name, or villages around coordinates")
    public SearchResponse search(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestParam(name = "q", defaultValue = "") String query
    ) {
        return service.search(authorization, worldId, query);
    }
}
