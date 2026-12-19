package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.DiplomacyDtos.DiplomacyResponse;
import com.tribalbattle.tribal_battle_api.game.dto.DiplomacyDtos.ProposeRequest;
import com.tribalbattle.tribal_battle_api.game.service.DiplomacyService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Diplomacy", description = "Relations in both directions and pacts between tribes.")
public class DiplomacyController {

    private final DiplomacyService service;

    @GetMapping("/tribes/{tribeId}/diplomacy")
    @Operation(summary = "How the tribe sees others, how they see it, and pacts offered (members)")
    public DiplomacyResponse diplomacy(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId
    ) {
        return service.diplomacy(authorization, tribeId);
    }

    @PostMapping("/tribes/{tribeId}/diplomacy/proposals")
    @Operation(summary = "Offer an alliance (ALLY) or non-aggression pact (NAP) to another tribe")
    public DiplomacyResponse propose(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @Valid @RequestBody ProposeRequest request
    ) {
        return service.propose(authorization, tribeId, request.otherTribeId(), request.type());
    }

    @PostMapping("/diplomacy/proposals/{proposalId}/accept")
    @Operation(summary = "Accept a pact offered to your tribe: both tribes are marked the same way")
    public DiplomacyResponse accept(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID proposalId
    ) {
        return service.accept(authorization, proposalId);
    }

    @DeleteMapping("/diplomacy/proposals/{proposalId}")
    @Operation(summary = "Decline a pact offered to your tribe, or withdraw one your tribe offered")
    public DiplomacyResponse decline(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID proposalId,
            @RequestParam UUID tribeId
    ) {
        return service.decline(authorization, proposalId, tribeId);
    }
}
