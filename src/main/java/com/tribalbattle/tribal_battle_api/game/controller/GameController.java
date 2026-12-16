package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.BuildRequest;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.GameConfigResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.JoinWorldRequest;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.PlayerResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.RecruitRequest;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.RenameVillageRequest;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.WorldResponse;
import com.tribalbattle.tribal_battle_api.game.service.GameService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Game", description = "Worlds, villages, construction and recruitment.")
public class GameController {

    private final GameService service;

    @GetMapping("/config")
    @Operation(summary = "Static building and unit definitions")
    public GameConfigResponse config() {
        return service.config();
    }

    @GetMapping("/worlds")
    @Operation(summary = "List worlds")
    public List<WorldResponse> worlds(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization
    ) {
        return service.worlds(authorization);
    }

    @PostMapping("/worlds/{worldId}/join")
    @Operation(summary = "Join a world and receive a starting village")
    public ResponseEntity<PlayerResponse> join(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @Valid @RequestBody(required = false) JoinWorldRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.join(authorization, worldId, request == null ? null : request.playerName()));
    }

    @GetMapping("/worlds/{worldId}/me")
    @Operation(summary = "Current player in a world")
    public PlayerResponse me(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.me(authorization, worldId);
    }

    @GetMapping("/villages/{villageId}")
    @Operation(summary = "Village state at server time")
    public VillageResponse village(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId
    ) {
        return service.village(authorization, villageId);
    }

    @PatchMapping("/villages/{villageId}")
    @Operation(summary = "Rename village")
    public VillageResponse rename(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @Valid @RequestBody RenameVillageRequest request
    ) {
        return service.rename(authorization, villageId, request.name());
    }

    @PostMapping("/villages/{villageId}/build")
    @Operation(summary = "Queue the next level of a building")
    public VillageResponse build(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @Valid @RequestBody BuildRequest request
    ) {
        return service.build(authorization, villageId, request.building());
    }

    @DeleteMapping("/villages/{villageId}/build/{orderId}")
    @Operation(summary = "Cancel a queued construction (full refund)")
    public VillageResponse cancelBuild(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @PathVariable UUID orderId
    ) {
        return service.cancelBuild(authorization, villageId, orderId);
    }

    @PostMapping("/villages/{villageId}/recruit")
    @Operation(summary = "Queue unit recruitment")
    public VillageResponse recruit(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @Valid @RequestBody RecruitRequest request
    ) {
        return service.recruit(authorization, villageId, request.unit(), request.amount());
    }

    @DeleteMapping("/villages/{villageId}/recruit/{orderId}")
    @Operation(summary = "Cancel the unrecruited part of an order (90% refund)")
    public VillageResponse cancelRecruit(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @PathVariable UUID orderId
    ) {
        return service.cancelRecruit(authorization, villageId, orderId);
    }
}
