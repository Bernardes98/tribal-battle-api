package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.BlockListResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.BlockRequest;
import com.tribalbattle.tribal_battle_api.game.service.BlockService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
@RequestMapping("/api/v1/game/worlds/{worldId}/blocks")
@RequiredArgsConstructor
@Tag(name = "Blocks", description = "Players whose messages you do not want.")
public class BlockController {

    private final BlockService service;

    @GetMapping
    @Operation(summary = "Players you blocked")
    public BlockListResponse list(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.list(authorization, worldId);
    }

    @PostMapping
    @Operation(summary = "Block a player by name: no more messages from them")
    public BlockListResponse block(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @Valid @RequestBody BlockRequest request
    ) {
        return service.block(authorization, worldId, request.name());
    }

    @DeleteMapping("/{playerId}")
    @Operation(summary = "Unblock a player")
    public BlockListResponse unblock(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID playerId
    ) {
        return service.unblock(authorization, worldId, playerId);
    }
}
