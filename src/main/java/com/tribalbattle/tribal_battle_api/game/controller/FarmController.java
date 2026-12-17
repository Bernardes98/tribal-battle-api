package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.FarmDtos.FarmResponse;
import com.tribalbattle.tribal_battle_api.game.dto.FarmDtos.FarmSendRequest;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.CommandResponse;
import com.tribalbattle.tribal_battle_api.game.service.FarmService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game/villages/{villageId}/farm")
@RequiredArgsConstructor
@Tag(name = "Farm assistant", description = "Saved troop groups and one-click raids on barbarian villages.")
public class FarmController {

    private final FarmService service;

    @GetMapping
    @Operation(summary = "Templates A and B and the barbarian villages around, with the last attack on each")
    public FarmResponse farm(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId
    ) {
        return service.farm(authorization, villageId);
    }

    @PutMapping("/templates/{slot}")
    @Operation(summary = "Save template A or B (units map)")
    public FarmResponse saveTemplate(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @PathVariable String slot,
            @RequestBody Map<String, Integer> units
    ) {
        return service.saveTemplate(authorization, villageId, slot, units);
    }

    @PostMapping("/send")
    @Operation(summary = "Attack a barbarian village with template A or B")
    public ResponseEntity<CommandResponse> send(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @Valid @RequestBody FarmSendRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.send(authorization, villageId, request));
    }
}
