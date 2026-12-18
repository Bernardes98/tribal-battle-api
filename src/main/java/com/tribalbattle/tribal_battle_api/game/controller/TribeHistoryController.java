package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.TribeHistoryDtos.TribeHistoryResponse;
import com.tribalbattle.tribal_battle_api.game.service.TribeHistoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Tribe history", description = "Timeline of a tribe: members, conquests, diplomacy and skills.")
public class TribeHistoryController {

    private final TribeHistoryService service;

    @GetMapping("/tribes/{tribeId}/history")
    @Operation(summary = "Latest lines of the tribe's history (members only); filter = all, members, war, diplomacy or skills")
    public TribeHistoryResponse history(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @RequestParam(required = false) String filter
    ) {
        return service.history(authorization, tribeId, filter);
    }
}
