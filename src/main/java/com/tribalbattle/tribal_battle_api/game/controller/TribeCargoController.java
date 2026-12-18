package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.TribeCargoDtos.AssignCargoRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TribeCargoDtos.CargoRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TribeCargoDtos.CargosResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.TribeResponse;
import com.tribalbattle.tribal_battle_api.game.service.TribeCargoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Tribe cargos", description = "Titles with permissions that the founder hands out to members.")
public class TribeCargoController {

    private final TribeCargoService service;

    @GetMapping("/tribes/{tribeId}/cargos")
    @Operation(summary = "The tribe's cargos and the permission catalog (members only)")
    public CargosResponse list(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                               @PathVariable UUID tribeId) {
        return service.list(authorization, tribeId);
    }

    @PostMapping("/tribes/{tribeId}/cargos")
    @Operation(summary = "Create a cargo (founder only)")
    public CargosResponse create(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                 @PathVariable UUID tribeId, @Valid @RequestBody CargoRequest request) {
        return service.create(authorization, tribeId, request);
    }

    @PutMapping("/cargos/{cargoId}")
    @Operation(summary = "Rename a cargo or change its permissions (founder only)")
    public CargosResponse update(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                 @PathVariable UUID cargoId, @Valid @RequestBody CargoRequest request) {
        return service.update(authorization, cargoId, request);
    }

    @DeleteMapping("/cargos/{cargoId}")
    @Operation(summary = "Delete a cargo; its members lose it (founder only)")
    public CargosResponse delete(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                 @PathVariable UUID cargoId) {
        return service.delete(authorization, cargoId);
    }

    @PutMapping("/tribes/{tribeId}/members/{playerId}/cargo")
    @Operation(summary = "Give a member a cargo, or take it away with cargoId null (founder only)")
    public TribeResponse assign(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                @PathVariable UUID tribeId, @PathVariable UUID playerId,
                                @RequestBody AssignCargoRequest request) {
        return service.assign(authorization, tribeId, playerId, request.cargoId());
    }
}
