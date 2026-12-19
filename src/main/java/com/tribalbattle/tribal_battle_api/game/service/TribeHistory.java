package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeEvent;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Writes the lines of a tribe's history. Kept free of other services so anything can call it. */
@Component
@RequiredArgsConstructor
public class TribeHistory {

    public enum Kind {
        FOUNDED, JOINED, LEFT, KICKED, ROLE, RECRUITING, CONQUERED, LOST, RELATION, SKILL, WAR
    }

    /** Kinds behind each filter of the history screen. */
    public static final Map<String, List<String>> FILTERS = Map.of(
            "MEMBERS", names(Kind.FOUNDED, Kind.JOINED, Kind.LEFT, Kind.KICKED, Kind.ROLE, Kind.RECRUITING),
            "WAR", names(Kind.CONQUERED, Kind.LOST, Kind.WAR),
            "DIPLOMACY", names(Kind.RELATION),
            "SKILLS", names(Kind.SKILL));

    private static final int MAX_TEXT = 300;

    private final GameTribeEventRepository eventRepository;
    private final Clock gameClock;

    public void record(UUID tribeId, Kind kind, String text, UUID playerId) {
        record(tribeId, kind, text, playerId, null, null);
    }

    public void record(UUID tribeId, Kind kind, String text, UUID playerId, Integer x, Integer y) {
        record(tribeId, kind, text, playerId, x, y, gameClock.instant());
    }

    public void record(UUID tribeId, Kind kind, String text, UUID playerId, Integer x, Integer y, java.time.Instant at) {
        if (tribeId == null) {
            return;
        }
        eventRepository.save(GameTribeEvent.builder()
                .tribeId(tribeId)
                .kind(kind.name())
                .text(text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text)
                .playerId(playerId)
                .x(x)
                .y(y)
                .createdAt(at)
                .build());
    }

    private static List<String> names(Kind... kinds) {
        return java.util.Arrays.stream(kinds).map(Enum::name).toList();
    }
}
