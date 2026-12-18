package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.TribeChatDtos.ChatMessageResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeChatDtos.ChatResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeChatDtos.ChatUnreadResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeChatMessage;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeChatRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The tribe chat: short lines from members, plus system lines about what happens to the tribe. */
@Service
@RequiredArgsConstructor
public class TribeChatService {

    public static final int HISTORY = 50;
    public static final int MAX_LENGTH = 500;
    /** At most one line per player in this time. */
    public static final Duration COOLDOWN = Duration.ofSeconds(1);

    private final GameAccess access;
    private final GameTribeChatRepository chatRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribeRepository tribeRepository;
    private final GamePlayerRepository playerRepository;

    /** The last lines, or only those after {@code after} when the client already has the rest. */
    @Transactional(readOnly = true)
    public ChatResponse read(String authorizationHeader, UUID worldId, Long after) {
        GamePlayer me = player(authorizationHeader, worldId);
        GameTribeMember member = memberRepository.findById(me.getId()).orElse(null);
        if (member == null) {
            return new ChatResponse(false, null, null, null, List.of(), 0, 0);
        }
        GameTribe tribe = tribeRepository.findById(member.getTribeId()).orElseThrow();
        List<GameTribeChatMessage> lines;
        if (after == null) {
            lines = new ArrayList<>(chatRepository.findAllByTribeIdOrderByIdDesc(tribe.getId(), PageRequest.of(0, HISTORY)));
            Collections.reverse(lines);
        } else {
            lines = chatRepository.findAllByTribeIdAndIdGreaterThanOrderByIdAsc(tribe.getId(), after, PageRequest.of(0, HISTORY));
        }
        return new ChatResponse(true, tribe.getId(), tribe.getTag(), tribe.getName(), toResponses(lines, me),
                unread(member), member.getChatReadId());
    }

    @Transactional(readOnly = true)
    public ChatUnreadResponse unread(String authorizationHeader, UUID worldId) {
        GamePlayer me = player(authorizationHeader, worldId);
        return memberRepository.findById(me.getId())
                .map(member -> new ChatUnreadResponse(true, unread(member)))
                .orElse(new ChatUnreadResponse(false, 0));
    }

    @Transactional
    public ChatMessageResponse post(String authorizationHeader, UUID worldId, String text) {
        GamePlayer me = player(authorizationHeader, worldId);
        GameTribeMember member = memberRepository.findById(me.getId())
                .orElseThrow(() -> GameException.conflict("CHAT_NO_TRIBE", "Entre numa tribo para usar o chat."));
        String body = clean(text);
        if (body.isEmpty()) {
            throw GameException.badRequest("CHAT_EMPTY", "Escreva alguma coisa.");
        }
        Instant now = access.now();
        chatRepository.findFirstByPlayerIdOrderByIdDesc(me.getId())
                .filter(last -> last.getCreatedAt().plus(COOLDOWN).isAfter(now))
                .ifPresent(last -> {
                    throw GameException.conflict("CHAT_TOO_FAST", "Calma: espere um instante antes de mandar outra mensagem.");
                });
        GameTribeChatMessage saved = chatRepository.save(GameTribeChatMessage.builder()
                .tribeId(member.getTribeId())
                .playerId(me.getId())
                .body(body)
                .createdAt(now)
                .build());
        // Your own line counts as read.
        member.setChatReadId(saved.getId());
        return toResponses(List.of(saved), me).get(0);
    }

    /** Marks everything up to this line as seen (never moves backwards). */
    @Transactional
    public ChatUnreadResponse markRead(String authorizationHeader, UUID worldId, long upTo) {
        GamePlayer me = player(authorizationHeader, worldId);
        GameTribeMember member = memberRepository.findById(me.getId())
                .orElseThrow(() -> GameException.conflict("CHAT_NO_TRIBE", "Entre numa tribo para usar o chat."));
        long last = chatRepository.findFirstByTribeIdOrderByIdDesc(member.getTribeId()).map(GameTribeChatMessage::getId).orElse(0L);
        member.setChatReadId(Math.max(member.getChatReadId(), Math.min(upTo, last)));
        return new ChatUnreadResponse(true, unread(member));
    }

    private long unread(GameTribeMember member) {
        return chatRepository.countByTribeIdAndIdGreaterThanAndPlayerIdIsNot(member.getTribeId(), member.getChatReadId(), member.getPlayerId())
                + chatRepository.countByTribeIdAndIdGreaterThanAndPlayerIdIsNull(member.getTribeId(), member.getChatReadId());
    }

    private GamePlayer player(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        return access.requirePlayer(user, worldId);
    }

    /** Trims, folds line breaks into spaces and drops other control characters. */
    static String clean(String text) {
        if (text == null) {
            return "";
        }
        String body = text.replaceAll("[\\r\\n\\t]+", " ").replaceAll("\\p{Cntrl}", "").trim();
        return body.length() > MAX_LENGTH ? body.substring(0, MAX_LENGTH) : body;
    }

    private List<ChatMessageResponse> toResponses(List<GameTribeChatMessage> lines, GamePlayer me) {
        Map<UUID, GamePlayer> authors = playerRepository.findAllById(lines.stream()
                        .map(GameTribeChatMessage::getPlayerId).filter(java.util.Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
        return lines.stream().map(line -> {
            GamePlayer author = line.getPlayerId() == null ? null : authors.get(line.getPlayerId());
            return new ChatMessageResponse(line.getId(), line.getPlayerId(),
                    author == null ? null : author.getName(), line.getBody(), line.getPlayerId() == null,
                    me.getId().equals(line.getPlayerId()), line.getCreatedAt());
        }).toList();
    }
}
