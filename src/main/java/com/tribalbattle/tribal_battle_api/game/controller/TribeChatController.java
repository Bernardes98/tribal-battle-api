package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.TribeChatDtos.ChatMessageResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeChatDtos.ChatPostRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TribeChatDtos.ChatResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeChatDtos.ChatUnreadResponse;
import com.tribalbattle.tribal_battle_api.game.service.TribeChatService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/game/worlds/{worldId}/tribe-chat")
@Tag(name = "Tribe chat", description = "Short live messages between members of a tribe.")
public class TribeChatController {

    private final TribeChatService service;

    @GetMapping
    @Operation(summary = "The last 50 lines, or only the lines after `after`")
    public ChatResponse read(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestParam(required = false) Long after
    ) {
        return service.read(authorization, worldId, after);
    }

    @GetMapping("/unread")
    @Operation(summary = "How many lines you have not seen")
    public ChatUnreadResponse unread(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.unread(authorization, worldId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Write a line")
    public ChatMessageResponse post(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @Valid @RequestBody ChatPostRequest request
    ) {
        return service.post(authorization, worldId, request.body(), request.quoteId());
    }

    @PostMapping("/read")
    @Operation(summary = "Mark the lines up to `upTo` as seen")
    public ChatUnreadResponse markRead(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestParam long upTo
    ) {
        return service.markRead(authorization, worldId, upTo);
    }
}
