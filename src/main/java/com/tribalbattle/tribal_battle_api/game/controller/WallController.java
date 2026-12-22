package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.WallDtos.WallPostRequest;
import com.tribalbattle.tribal_battle_api.game.dto.WallDtos.WallResponse;
import com.tribalbattle.tribal_battle_api.game.service.WallService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game/players/{playerId}/wall")
@RequiredArgsConstructor
@Tag(name = "Wall", description = "Public messages on a player's profile.")
public class WallController {

    private final WallService service;

    @GetMapping
    @Operation(summary = "The latest 50 messages on this player's wall")
    public WallResponse wall(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                             @PathVariable UUID playerId) {
        return service.wall(authorization, playerId);
    }

    @PostMapping
    @Operation(summary = "Write on this player's wall")
    public WallResponse post(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                             @PathVariable UUID playerId, @RequestBody WallPostRequest request) {
        return service.post(authorization, playerId, request);
    }

    @DeleteMapping("/{postId}")
    @Operation(summary = "Delete a message: the wall's owner or its author")
    public WallResponse delete(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                               @PathVariable UUID playerId, @PathVariable UUID postId) {
        return service.delete(authorization, playerId, postId);
    }
}
