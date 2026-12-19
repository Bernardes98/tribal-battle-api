package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.BuildRequest;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.GameConfigResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.JoinWorldRequest;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.PlayerResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.RecruitRequest;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.RenameVillageRequest;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.WorldResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.CommandResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.MapResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.MovementsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ReportListResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ReportResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.SendCommandRequest;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.TravelPreviewResponse;
import com.tribalbattle.tribal_battle_api.game.service.GameService;
import com.tribalbattle.tribal_battle_api.game.service.WarService;
import org.springframework.web.bind.annotation.RequestParam;
import java.util.Map;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Game", description = "Worlds, villages, construction and recruitment.")
public class GameController {

    private final GameService service;
    private final WarService war;
    private final com.tribalbattle.tribal_battle_api.game.service.EncyclopediaService encyclopedia;

    @GetMapping("/config")
    @Operation(summary = "Static building and unit definitions")
    public GameConfigResponse config() {
        return service.config();
    }

    @GetMapping("/encyclopedia")
    @Operation(summary = "Reference tables: every building and research level, units and combat rules")
    public com.tribalbattle.tribal_battle_api.game.service.EncyclopediaService.EncyclopediaResponse encyclopedia() {
        return encyclopedia.encyclopedia();
    }

    @GetMapping("/worlds")
    @Operation(summary = "List worlds")
    public List<WorldResponse> worlds(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization
    ) {
        return service.worlds(authorization);
    }

    @PostMapping("/worlds/{worldId}/join")
    @Operation(summary = "Join a world and receive a starting village")
    public ResponseEntity<PlayerResponse> join(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @Valid @RequestBody(required = false) JoinWorldRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.join(authorization, worldId, request == null ? null : request.playerName(),
                        request == null ? null : request.inviteCode()));
    }

    @GetMapping("/invites/{code}")
    @Operation(summary = "The private world an invitation code opens")
    public WorldResponse invite(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable String code
    ) {
        return service.invite(authorization, code);
    }

    @GetMapping("/worlds/{worldId}/me")
    @Operation(summary = "Current player in a world")
    public PlayerResponse me(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.me(authorization, worldId);
    }

    @GetMapping("/villages/{villageId}")
    @Operation(summary = "Village state at server time")
    public VillageResponse village(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId
    ) {
        return service.village(authorization, villageId);
    }

    @PatchMapping("/villages/{villageId}")
    @Operation(summary = "Rename village")
    public VillageResponse rename(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @Valid @RequestBody RenameVillageRequest request
    ) {
        return service.rename(authorization, villageId, request.name());
    }

    @PostMapping("/villages/{villageId}/build")
    @Operation(summary = "Queue the next level of a building")
    public VillageResponse build(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @Valid @RequestBody BuildRequest request
    ) {
        return service.build(authorization, villageId, request.building());
    }

    @DeleteMapping("/villages/{villageId}/build/{orderId}")
    @Operation(summary = "Cancel a queued construction (full refund)")
    public VillageResponse cancelBuild(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @PathVariable UUID orderId
    ) {
        return service.cancelBuild(authorization, villageId, orderId);
    }

    @PostMapping("/villages/{villageId}/recruit")
    @Operation(summary = "Queue unit recruitment")
    public VillageResponse recruit(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @Valid @RequestBody RecruitRequest request
    ) {
        return service.recruit(authorization, villageId, request.unit(), request.amount());
    }

    @DeleteMapping("/villages/{villageId}/recruit/{orderId}")
    @Operation(summary = "Cancel the unrecruited part of an order (90% refund)")
    public VillageResponse cancelRecruit(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @PathVariable UUID orderId
    ) {
        return service.cancelRecruit(authorization, villageId, orderId);
    }

    // ------------------------------------------------------------ map & war

    @GetMapping("/worlds/{worldId}/map")
    @Operation(summary = "Villages around a coordinate")
    public MapResponse map(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestParam int x,
            @RequestParam int y,
            @RequestParam(defaultValue = "15") int radius
    ) {
        return war.map(authorization, worldId, x, y, radius);
    }

    @PutMapping("/commands/{commandId}/label")
    @Operation(summary = "Label an attack coming at your village or your tribe (blank clears it)")
    public com.tribalbattle.tribal_battle_api.game.dto.GameDtos.CommandResponse labelIncoming(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID commandId,
            @RequestBody com.tribalbattle.tribal_battle_api.game.dto.GameDtos.LabelRequest request
    ) {
        return war.labelIncoming(authorization, commandId, request == null ? null : request.label());
    }

    @GetMapping("/worlds/{worldId}/tribe-incoming")
    @Operation(summary = "Attacks coming at the villages of your tribe")
    public com.tribalbattle.tribal_battle_api.game.dto.GameDtos.TribeIncomingResponse tribeIncoming(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return war.tribeIncoming(authorization, worldId);
    }

    @GetMapping("/worlds/{worldId}/reports")
    @Operation(summary = "Latest reports of the player")
    public ReportListResponse reports(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestParam(required = false) String filter,
            @RequestParam(required = false) String q
    ) {
        return war.reports(authorization, worldId, filter, q);
    }

    @PostMapping("/worlds/{worldId}/reports/read-all")
    @Operation(summary = "Mark every report as read")
    public com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ReportBulkResponse readAllReports(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return war.markAllReportsRead(authorization, worldId);
    }

    @PostMapping("/worlds/{worldId}/reports/delete")
    @Operation(summary = "Delete the given reports, or every read, unstarred report when ids is null")
    public com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ReportBulkResponse deleteReports(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestBody com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ReportIdsRequest request
    ) {
        return war.deleteReports(authorization, worldId, request.ids());
    }

    @PutMapping("/reports/{reportId}/star")
    @Operation(summary = "Star or unstar a report")
    public com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ReportSummary starReport(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID reportId,
            @RequestBody com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ReportStarRequest request
    ) {
        return war.starReport(authorization, reportId, request.starred());
    }

    @GetMapping("/reports/{reportId}")
    @Operation(summary = "Read a report (marks it as read)")
    public ReportResponse report(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID reportId
    ) {
        return war.report(authorization, reportId);
    }

    @DeleteMapping("/reports/{reportId}")
    @Operation(summary = "Delete a report")
    public ResponseEntity<Void> deleteReport(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID reportId
    ) {
        war.deleteReport(authorization, reportId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/villages/{villageId}/movements")
    @Operation(summary = "Commands and support involving the village")
    public MovementsResponse movements(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId
    ) {
        return war.movements(authorization, villageId);
    }

    @PostMapping("/villages/{villageId}/commands/preview")
    @Operation(summary = "Travel time for a group of units")
    public TravelPreviewResponse preview(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @RequestParam UUID targetVillageId,
            @RequestBody Map<String, Integer> units
    ) {
        return war.preview(authorization, villageId, targetVillageId, units);
    }

    @PostMapping("/villages/{villageId}/commands")
    @Operation(summary = "Send an attack or support")
    public ResponseEntity<CommandResponse> send(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @Valid @RequestBody SendCommandRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(war.send(authorization, villageId, request));
    }

    @PostMapping("/villages/{villageId}/commands/{commandId}/cancel")
    @Operation(summary = "Call troops back (first 10 minutes only)")
    public CommandResponse cancelCommand(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @PathVariable UUID commandId
    ) {
        return war.cancel(authorization, villageId, commandId);
    }

    @PostMapping("/villages/{villageId}/supports/{supportId}/return")
    @Operation(summary = "Send stationed support home (owner or host)")
    public MovementsResponse returnSupport(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @PathVariable UUID supportId
    ) {
        return war.sendSupportHome(authorization, villageId, supportId);
    }
}
