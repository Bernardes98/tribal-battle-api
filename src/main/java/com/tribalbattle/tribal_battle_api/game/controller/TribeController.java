package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.CreateTribeRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.InviteRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.InviteResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.MyTribeResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.PlayerProfileResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.RankingResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.RelationRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.RoleRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.TribeResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.UpdateTribeRequest;
import com.tribalbattle.tribal_battle_api.game.service.TribeService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Tribes", description = "Tribes, diplomacy, rankings and player profiles.")
public class TribeController {

    private final TribeService service;

    @GetMapping("/worlds/{worldId}/tribe")
    @Operation(summary = "My tribe and pending invites")
    public MyTribeResponse mine(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.mine(authorization, worldId);
    }

    @PostMapping("/worlds/{worldId}/tribes")
    @Operation(summary = "Found a tribe")
    public ResponseEntity<TribeResponse> create(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @Valid @RequestBody CreateTribeRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(authorization, worldId, request));
    }

    @GetMapping("/worlds/{worldId}/ranking")
    @Operation(summary = "Player and tribe rankings, for the whole world or one continent (continent=K45)")
    public RankingResponse ranking(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestParam(required = false) String continent
    ) {
        return service.ranking(authorization, worldId, continent);
    }

    @GetMapping("/players/{playerId}")
    @Operation(summary = "Public player profile")
    public PlayerProfileResponse player(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID playerId
    ) {
        return service.player(authorization, playerId);
    }

    @GetMapping("/tribes/{tribeId}")
    @Operation(summary = "Tribe page")
    public TribeResponse tribe(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId
    ) {
        return service.publicTribe(authorization, tribeId);
    }

    @PatchMapping("/tribes/{tribeId}")
    @Operation(summary = "Edit tribe description (leaders)")
    public TribeResponse update(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @Valid @RequestBody UpdateTribeRequest request
    ) {
        return service.updateDescription(authorization, tribeId, request.description());
    }

    @PutMapping("/tribes/{tribeId}/crest")
    @Operation(summary = "Change the tribe's coat of arms (description permission)")
    public TribeResponse crest(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @RequestBody com.tribalbattle.tribal_battle_api.game.dto.ProfileDtos.CrestRequest request
    ) {
        return service.updateCrest(authorization, tribeId, request);
    }

    @DeleteMapping("/tribes/{tribeId}")
    @Operation(summary = "Disband tribe (founder)")
    public ResponseEntity<Void> disband(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId
    ) {
        service.disband(authorization, tribeId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/tribes/{tribeId}/leave")
    @Operation(summary = "Leave tribe")
    public ResponseEntity<Void> leave(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId
    ) {
        service.leave(authorization, tribeId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/tribes/{tribeId}/invites")
    @Operation(summary = "Invite a player by name (leaders)")
    public ResponseEntity<InviteResponse> invite(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @Valid @RequestBody InviteRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.invite(authorization, tribeId, request.playerName()));
    }

    @PostMapping("/invites/{inviteId}/accept")
    @Operation(summary = "Accept an invite")
    public TribeResponse accept(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID inviteId
    ) {
        return service.acceptInvite(authorization, inviteId);
    }

    @DeleteMapping("/invites/{inviteId}")
    @Operation(summary = "Decline (invitee) or withdraw (leaders) an invite")
    public ResponseEntity<Void> deleteInvite(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID inviteId
    ) {
        service.deleteInvite(authorization, inviteId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/tribes/{tribeId}/members/{playerId}/role")
    @Operation(summary = "Change a member's role (founder)")
    public TribeResponse role(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @PathVariable UUID playerId,
            @Valid @RequestBody RoleRequest request
    ) {
        return service.setRole(authorization, tribeId, playerId, request.role());
    }

    @DeleteMapping("/tribes/{tribeId}/members/{playerId}")
    @Operation(summary = "Kick a member (leaders)")
    public TribeResponse kick(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @PathVariable UUID playerId
    ) {
        return service.kick(authorization, tribeId, playerId);
    }

    @PutMapping("/tribes/{tribeId}/relations/{otherTribeId}")
    @Operation(summary = "Set diplomacy towards another tribe: ALLY, NAP, ENEMY or NONE (leaders)")
    public TribeResponse relation(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @PathVariable UUID otherTribeId,
            @Valid @RequestBody RelationRequest request
    ) {
        return service.setRelation(authorization, tribeId, otherTribeId, request.type());
    }
}
