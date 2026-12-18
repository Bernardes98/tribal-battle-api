package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.PresetDtos.PresetRequest;
import com.tribalbattle.tribal_battle_api.game.dto.PresetDtos.PresetsResponse;
import com.tribalbattle.tribal_battle_api.game.service.PresetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/game/worlds/{worldId}/presets")
@Tag(name = "Troop presets", description = "Named groups of troops that fill the send form with one click.")
public class PresetController {

    private final PresetService service;

    @GetMapping
    @Operation(summary = "Your troop presets, by name")
    public PresetsResponse list(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.list(authorization, worldId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Save a new troop preset")
    public PresetsResponse create(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @Valid @RequestBody PresetRequest request
    ) {
        return service.create(authorization, worldId, request);
    }

    @PutMapping("/{presetId}")
    @Operation(summary = "Rename a preset or change its troops")
    public PresetsResponse update(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID presetId,
            @Valid @RequestBody PresetRequest request
    ) {
        return service.update(authorization, worldId, presetId, request);
    }

    @DeleteMapping("/{presetId}")
    @Operation(summary = "Delete a preset")
    public PresetsResponse delete(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID presetId
    ) {
        return service.delete(authorization, worldId, presetId);
    }
}
