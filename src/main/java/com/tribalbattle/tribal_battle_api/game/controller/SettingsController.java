package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.SettingsDtos.PlayerSettings;
import com.tribalbattle.tribal_battle_api.game.dto.SettingsDtos.SettingsRequest;
import com.tribalbattle.tribal_battle_api.game.service.SettingsService;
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
@RequestMapping("/api/v1/game/worlds/{worldId}/settings")
@RequiredArgsConstructor
@Tag(name = "Settings", description = "Alert, sound and display preferences.")
public class SettingsController {

    private final SettingsService service;

    @GetMapping
    @Operation(summary = "Your alert, sound and display preferences")
    public PlayerSettings settings(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.settings(authorization, worldId);
    }

    @PutMapping
    @Operation(summary = "Change some of your preferences; fields left out keep their value")
    public PlayerSettings update(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestBody SettingsRequest request
    ) {
        return service.update(authorization, worldId, request);
    }
}
