package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.MarkerDtos.FavoriteRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MarkerDtos.MarkRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MarkerDtos.MarkersResponse;
import com.tribalbattle.tribal_battle_api.game.service.MarkerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/game/worlds/{worldId}/markers")
@Tag(name = "Map markers", description = "Colours for players and tribes on the map, and favourite villages.")
public class MarkerController {

    private final MarkerService service;

    @GetMapping
    @Operation(summary = "Your marks, the ones your tribe shared, and your favourite villages")
    public MarkersResponse state(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.state(authorization, worldId);
    }

    @PutMapping("/marks")
    @Operation(summary = "Colour a player or a tribe on the map")
    public MarkersResponse mark(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @Valid @RequestBody MarkRequest request
    ) {
        return service.mark(authorization, worldId, request);
    }

    @DeleteMapping("/marks/{targetType}/{targetId}")
    @Operation(summary = "Remove a mark")
    public MarkersResponse unmark(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable String targetType,
            @PathVariable UUID targetId
    ) {
        return service.unmark(authorization, worldId, targetType, targetId);
    }

    @PutMapping("/favorites/{villageId}")
    @Operation(summary = "Add a village to your favourites, or change its note")
    public MarkersResponse favorite(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID villageId,
            @Valid @RequestBody(required = false) FavoriteRequest request
    ) {
        return service.favorite(authorization, worldId, villageId, request);
    }

    @DeleteMapping("/favorites/{villageId}")
    @Operation(summary = "Remove a village from your favourites")
    public MarkersResponse unfavorite(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID villageId
    ) {
        return service.unfavorite(authorization, worldId, villageId);
    }
}
