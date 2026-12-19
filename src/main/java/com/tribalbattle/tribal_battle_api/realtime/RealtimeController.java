package com.tribalbattle.tribal_battle_api.realtime;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.service.GameAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/realtime")
@RequiredArgsConstructor
@Tag(name = "Realtime", description = "Server-sent events: what changed, as it happens.")
public class RealtimeController {

    private final RealtimeHub hub;
    private final GameAccess access;
    private final GamePlayerRepository playerRepository;

    @GetMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Event stream of the signed-in account (send the token in Authorization)")
    public SseEmitter stream(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            HttpServletResponse response
    ) {
        AppUser user = access.requireUser(authorization);
        Set<UUID> players = playerRepository.findAllByUserId(user.getId()).stream()
                .map(GamePlayer::getId)
                .collect(Collectors.toSet());
        // Tell nginx not to hold the events back in its buffer.
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
        return hub.open(user.getId(), players);
    }
}
