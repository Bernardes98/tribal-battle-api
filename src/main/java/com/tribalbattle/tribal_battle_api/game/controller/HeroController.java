package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.HeroDtos.EquipRequest;
import com.tribalbattle.tribal_battle_api.game.dto.HeroDtos.HeroResponse;
import com.tribalbattle.tribal_battle_api.game.service.HeroService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game/worlds/{worldId}/hero")
@RequiredArgsConstructor
@Tag(name = "Hero", description = "The player's hero and its items.")
public class HeroController {

    private final HeroService service;

    @GetMapping
    @Operation(summary = "Where the hero is, the item it carries and every item found")
    public HeroResponse hero(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.hero(authorization, worldId);
    }

    @PostMapping("/equip")
    @Operation(summary = "Give the hero an item it found, or take it off with a null item")
    public HeroResponse equip(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestBody EquipRequest request
    ) {
        return service.equip(authorization, worldId, request.item());
    }
}
