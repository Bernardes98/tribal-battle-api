package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.SitterDtos.SitterOverview;
import com.tribalbattle.tribal_battle_api.game.dto.SitterDtos.SitterRequest;
import com.tribalbattle.tribal_battle_api.game.service.SitterService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@RequestMapping("/api/v1/game/worlds/{worldId}")
@RequiredArgsConstructor
@Tag(name = "Sitter", description = "A trusted player who plays the account while the owner is away.")
public class SitterController {

    private final SitterService service;

    @GetMapping("/sitter")
    @Operation(summary = "My sitter, the accounts I sit and what my sitter did")
    public SitterOverview overview(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                   @PathVariable UUID worldId) {
        return service.overview(authorization, worldId);
    }

    @PutMapping("/sitter")
    @Operation(summary = "Name a player of this world as my sitter")
    public SitterOverview name(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                               @PathVariable UUID worldId, @RequestBody SitterRequest request) {
        return service.name(authorization, worldId, request == null ? null : request.name());
    }

    @DeleteMapping("/sitter")
    @Operation(summary = "Remove my sitter")
    public SitterOverview remove(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                 @PathVariable UUID worldId) {
        return service.remove(authorization, worldId);
    }

    @DeleteMapping("/sitting/{ownerPlayerId}")
    @Operation(summary = "Give back an account I sit")
    public SitterOverview leave(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                @PathVariable UUID worldId, @PathVariable UUID ownerPlayerId) {
        return service.leave(authorization, worldId, ownerPlayerId);
    }
}
