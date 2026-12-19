package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.WarDtos.DeclareWarRequest;
import com.tribalbattle.tribal_battle_api.game.dto.WarDtos.WarResponse;
import com.tribalbattle.tribal_battle_api.game.dto.WarDtos.WarsResponse;
import com.tribalbattle.tribal_battle_api.game.service.TribeWarService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Wars", description = "Declared wars between tribes and their score.")
public class TribeWarController {

    private final TribeWarService service;

    @GetMapping("/worlds/{worldId}/wars")
    @Operation(summary = "Active wars of the world, then the most recent ended ones")
    public WarsResponse world(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.world(authorization, worldId);
    }

    @GetMapping("/tribes/{tribeId}/wars")
    @Operation(summary = "Every war of a tribe, newest first")
    public WarsResponse ofTribe(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId
    ) {
        return service.ofTribe(authorization, tribeId);
    }

    @GetMapping("/wars/{warId}")
    @Operation(summary = "One war and its score")
    public WarResponse war(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID warId
    ) {
        return service.war(authorization, warId);
    }

    @PostMapping("/tribes/{tribeId}/wars")
    @Operation(summary = "Declare war on another tribe (diplomacy permission)")
    public ResponseEntity<WarResponse> declare(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @Valid @RequestBody DeclareWarRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.declare(authorization, tribeId, request.otherTribeId(), request.reason()));
    }

    @PostMapping("/wars/{warId}/peace")
    @Operation(summary = "Offer peace for your tribe, or accept the peace the other side offered")
    public WarResponse peace(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID warId,
            @RequestParam UUID tribeId
    ) {
        return service.peace(authorization, warId, tribeId);
    }

    @DeleteMapping("/wars/{warId}/peace")
    @Operation(summary = "Withdraw your peace offer, or turn down the other side's")
    public WarResponse refusePeace(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID warId,
            @RequestParam UUID tribeId
    ) {
        return service.refusePeace(authorization, warId, tribeId);
    }
}
