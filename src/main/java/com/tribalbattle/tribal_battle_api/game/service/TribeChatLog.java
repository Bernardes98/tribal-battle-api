package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeChatMessage;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeChatRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/**
 * System lines in the tribe chat (someone joined, a village was taken...). Kept apart from
 * {@link TribeChatService} so the battle code can use it without depending on player access.
 */
@Component
@RequiredArgsConstructor
public class TribeChatLog {

    private final GameTribeChatRepository chatRepository;
    private final GameTribeMemberRepository memberRepository;
    private final Clock gameClock;
    private final com.tribalbattle.tribal_battle_api.realtime.RealtimeHub realtime;

    /** A system line in the tribe's chat, written by the game. Returns its id. */
    @Transactional
    public long system(UUID tribeId, String text) {
        long id = chatRepository.save(GameTribeChatMessage.builder()
                .tribeId(tribeId)
                .body(text.length() > TribeChatService.MAX_LENGTH ? text.substring(0, TribeChatService.MAX_LENGTH) : text)
                .createdAt(gameClock.instant())
                .build()).getId();
        announce(tribeId);
        return id;
    }

    /** Tells the tribe's members online that the chat has a new line. */
    public void announce(UUID tribeId) {
        realtime.toPlayers(memberRepository.findAllByTribeId(tribeId).stream()
                .map(com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember::getPlayerId).toList(),
                "chat", java.util.Map.of("tribeId", tribeId));
    }

    /** A system line in the tribe of this player, if they have one. */
    @Transactional
    public void systemForPlayer(UUID playerId, String text) {
        if (playerId == null) {
            return;
        }
        memberRepository.findById(playerId).ifPresent(member -> system(member.getTribeId(), text));
    }

    /** Id of the tribe's newest line, 0 when the chat is empty. A new member starts from here. */
    @Transactional(readOnly = true)
    public long lastId(UUID tribeId) {
        return chatRepository.findFirstByTribeIdOrderByIdDesc(tribeId).map(GameTribeChatMessage::getId).orElse(0L);
    }
}
