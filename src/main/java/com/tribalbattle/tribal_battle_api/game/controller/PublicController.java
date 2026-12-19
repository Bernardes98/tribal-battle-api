package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.PublicDtos.PublicOverview;
import com.tribalbattle.tribal_battle_api.game.dto.PublicDtos.PublicRanking;
import com.tribalbattle.tribal_battle_api.game.service.PublicService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/public")
@Tag(name = "Public", description = "What the front page shows without an account.")
public class PublicController {

    private final PublicService service;

    @GetMapping("/overview")
    @Operation(summary = "Worlds, numbers, the top of the busiest world and the latest winners")
    public PublicOverview overview() {
        return service.overview();
    }

    @GetMapping("/worlds/{worldId}/ranking")
    @Operation(summary = "Top 50 players and top 20 tribes of a world")
    public PublicRanking ranking(@PathVariable UUID worldId) {
        return service.ranking(worldId);
    }
}
