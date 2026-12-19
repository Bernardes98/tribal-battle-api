package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.PollDtos.CreatePollRequest;
import com.tribalbattle.tribal_battle_api.game.dto.PollDtos.PollsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.PollDtos.VoteRequest;
import com.tribalbattle.tribal_battle_api.game.service.TribePollService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
@Tag(name = "Tribe polls", description = "Questions the tribe votes on.")
public class TribePollController {

    private final TribePollService service;

    @GetMapping("/tribes/{tribeId}/polls")
    @Operation(summary = "Open polls of the tribe, then the most recent closed ones (members)")
    public PollsResponse polls(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId
    ) {
        return service.polls(authorization, tribeId);
    }

    @PostMapping("/tribes/{tribeId}/polls")
    @Operation(summary = "Open a poll: 2 to 6 options, hours 24, 72, 168 or null (polls permission)")
    public ResponseEntity<PollsResponse> create(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @Valid @RequestBody CreatePollRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(authorization, tribeId, request.question(),
                request.options(), Boolean.TRUE.equals(request.multiple()), Boolean.TRUE.equals(request.secret()), request.hours()));
    }

    @PutMapping("/polls/{pollId}/vote")
    @Operation(summary = "Vote, change the vote, or take it back with an empty list")
    public PollsResponse vote(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID pollId,
            @Valid @RequestBody VoteRequest request
    ) {
        return service.vote(authorization, pollId, request.optionIds());
    }

    @PostMapping("/polls/{pollId}/close")
    @Operation(summary = "Close a poll early (its author or the polls permission)")
    public PollsResponse close(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID pollId
    ) {
        return service.close(authorization, pollId);
    }

    @DeleteMapping("/polls/{pollId}")
    @Operation(summary = "Delete a poll (its author or the polls permission)")
    public PollsResponse delete(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID pollId
    ) {
        return service.delete(authorization, pollId);
    }
}
