package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.NewThreadRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.NewTopicRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.ReplyRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.ThreadListResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.ThreadResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.TopicResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.TopicSummary;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.UnreadResponse;
import com.tribalbattle.tribal_battle_api.game.service.MessageService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Messages", description = "Private messages and tribe forums.")
public class MessageController {

    private final MessageService service;

    @GetMapping("/worlds/{worldId}/unread")
    @Operation(summary = "Unread conversations and reports")
    public UnreadResponse unread(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.unread(authorization, worldId);
    }

    @GetMapping("/worlds/{worldId}/messages")
    @Operation(summary = "My conversations, latest first")
    public ThreadListResponse threads(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.threads(authorization, worldId);
    }

    @PostMapping("/worlds/{worldId}/messages")
    @Operation(summary = "Start a conversation with one or more players")
    public ResponseEntity<ThreadResponse> create(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @Valid @RequestBody NewThreadRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(authorization, worldId, request));
    }

    @GetMapping("/messages/{threadId}")
    @Operation(summary = "Read a conversation (marks it read)")
    public ThreadResponse thread(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID threadId
    ) {
        return service.thread(authorization, threadId);
    }

    @PostMapping("/messages/{threadId}/replies")
    @Operation(summary = "Reply to a conversation")
    public ThreadResponse reply(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID threadId,
            @Valid @RequestBody ReplyRequest request
    ) {
        return service.reply(authorization, threadId, request.body());
    }

    @DeleteMapping("/messages/{threadId}")
    @Operation(summary = "Archive a conversation until someone writes again")
    public ResponseEntity<Void> archive(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID threadId
    ) {
        service.archive(authorization, threadId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/tribes/{tribeId}/forum")
    @Operation(summary = "Forum topics of my tribe")
    public List<TopicSummary> topics(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId
    ) {
        return service.topics(authorization, tribeId);
    }

    @PostMapping("/tribes/{tribeId}/circular")
    @Operation(summary = "Send a circular to every member of your tribe (founder and leaders only)")
    public ResponseEntity<ThreadResponse> circular(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @Valid @RequestBody com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.CircularRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.circular(authorization, tribeId, request.subject(), request.body()));
    }

    @PostMapping("/tribes/{tribeId}/forum")
    @Operation(summary = "Open a forum topic")
    public ResponseEntity<TopicResponse> createTopic(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @Valid @RequestBody NewTopicRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createTopic(authorization, tribeId, request));
    }

    @GetMapping("/forum/{topicId}")
    @Operation(summary = "Read a forum topic")
    public TopicResponse topic(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID topicId
    ) {
        return service.topic(authorization, topicId);
    }

    @PostMapping("/forum/{topicId}/posts")
    @Operation(summary = "Post in a forum topic")
    public TopicResponse post(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID topicId,
            @Valid @RequestBody ReplyRequest request
    ) {
        return service.post(authorization, topicId, request.body(), request.quoteId());
    }

    @DeleteMapping("/forum/{topicId}")
    @Operation(summary = "Delete a topic (author or tribe leaders)")
    public ResponseEntity<Void> deleteTopic(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID topicId
    ) {
        service.deleteTopic(authorization, topicId);
        return ResponseEntity.noContent().build();
    }
}
