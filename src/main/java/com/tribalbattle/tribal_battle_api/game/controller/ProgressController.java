package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.AchievementsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.EventsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.FeatRankingResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.MedalResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.ProgressSummaryResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.QuestsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.TitleRequest;
import com.tribalbattle.tribal_battle_api.game.service.ProgressService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Progress", description = "Starter quests, medals, world events and feat rankings.")
public class ProgressController {

    private final ProgressService service;

    @GetMapping("/worlds/{worldId}/events")
    @Operation(summary = "The world event running now and the next one")
    public EventsResponse events(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.events(authorization, worldId);
    }

    @PutMapping("/worlds/{worldId}/achievements/title")
    @Operation(summary = "Show the title of one of your medals after your name, or take it off with a null code")
    public AchievementsResponse chooseTitle(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestBody TitleRequest request
    ) {
        return service.chooseTitle(authorization, worldId, request == null ? null : request.code());
    }

    @GetMapping("/worlds/{worldId}/progress")
    @Operation(summary = "Quests ready to claim, new medals and the current event")
    public ProgressSummaryResponse progress(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.summary(authorization, worldId);
    }

    @GetMapping("/worlds/{worldId}/achievements")
    @Operation(summary = "All medals with the player's progress towards each")
    public AchievementsResponse achievements(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.achievements(authorization, worldId);
    }

    @PostMapping("/worlds/{worldId}/achievements/seen")
    @Operation(summary = "Mark the player's medals as seen")
    public ResponseEntity<Void> seen(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        service.markAchievementsSeen(authorization, worldId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/players/{playerId}/medals")
    @Operation(summary = "Medals a player has earned")
    public List<MedalResponse> medals(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID playerId
    ) {
        return service.medals(authorization, playerId);
    }

    @GetMapping("/worlds/{worldId}/quests")
    @Operation(summary = "Starter quests and their progress")
    public QuestsResponse quests(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.quests(authorization, worldId);
    }

    @PostMapping("/villages/{villageId}/quests/{code}/claim")
    @Operation(summary = "Claim a finished quest's reward into a village")
    public QuestsResponse claim(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @PathVariable String code
    ) {
        return service.claim(authorization, villageId, code);
    }

    @GetMapping("/worlds/{worldId}/rankings/feats")
    @Operation(summary = "Attacker, defender, looter and conqueror rankings for this week or all time")
    public FeatRankingResponse featRanking(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestParam(defaultValue = "WEEK") String period
    ) {
        return service.featRanking(authorization, worldId, period);
    }
}
