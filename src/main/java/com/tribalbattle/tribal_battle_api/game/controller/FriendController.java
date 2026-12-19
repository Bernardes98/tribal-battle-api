package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.FriendDtos.AddFriendRequest;
import com.tribalbattle.tribal_battle_api.game.dto.FriendDtos.FriendsResponse;
import com.tribalbattle.tribal_battle_api.game.service.FriendService;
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
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Friends", description = "Friends inside a world and who of them is online.")
public class FriendController {

    private final FriendService service;

    @GetMapping("/worlds/{worldId}/friends")
    @Operation(summary = "Friends (online first), requests received and sent")
    public FriendsResponse list(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.list(authorization, worldId);
    }

    @PostMapping("/worlds/{worldId}/friends")
    @Operation(summary = "Ask a player to be your friend; accepts if they already asked you")
    public FriendsResponse add(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @Valid @RequestBody AddFriendRequest request
    ) {
        return service.add(authorization, worldId, request.playerName());
    }

    @PostMapping("/friends/{requestId}/accept")
    @Operation(summary = "Accept a friend request")
    public FriendsResponse accept(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID requestId
    ) {
        return service.acceptRequest(authorization, requestId);
    }

    @DeleteMapping("/friends/{requestId}")
    @Operation(summary = "Decline a request, withdraw yours, or end a friendship")
    public FriendsResponse remove(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID requestId
    ) {
        return service.remove(authorization, requestId);
    }
}
