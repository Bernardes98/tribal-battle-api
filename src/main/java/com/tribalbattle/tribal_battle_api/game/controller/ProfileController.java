package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.ProfileDtos.ProfileRequest;
import com.tribalbattle.tribal_battle_api.game.dto.ProfileDtos.ProfileResponse;
import com.tribalbattle.tribal_battle_api.game.service.ProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game/worlds/{worldId}/profile")
@RequiredArgsConstructor
@Tag(name = "Profile", description = "The player's coat of arms, motto and about text.")
public class ProfileController {

    private final ProfileService service;

    @GetMapping
    @Operation(summary = "My coat of arms, motto and about text, with the crest options")
    public ProfileResponse profile(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.profile(authorization, worldId);
    }

    @PutMapping
    @Operation(summary = "Change my coat of arms, motto or about text; null fields stay as they are")
    public ProfileResponse update(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestBody ProfileRequest request
    ) {
        return service.update(authorization, worldId, request);
    }
}
