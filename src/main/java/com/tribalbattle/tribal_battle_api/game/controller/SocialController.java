package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.SocialDtos.ReactRequest;
import com.tribalbattle.tribal_battle_api.game.dto.SocialDtos.ReactResponse;
import com.tribalbattle.tribal_battle_api.game.service.SocialService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game/worlds/{worldId}/reactions")
@RequiredArgsConstructor
@Tag(name = "Reactions", description = "Themed reactions to tribe chat lines and forum posts.")
public class SocialController {

    private final SocialService service;

    @PostMapping
    @Operation(summary = "Add or take back a reaction on a chat line (CHAT:<id>) or forum post (FORUM:<id>) of your tribe")
    public ReactResponse react(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                               @PathVariable UUID worldId, @RequestBody ReactRequest request) {
        return service.react(authorization, worldId, request);
    }
}
