package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.TribeChatDtos.ChatMessageResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeChatDtos.SharedReportRef;
import com.tribalbattle.tribal_battle_api.game.dto.TribeChatDtos.SharedReportResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameReport;
import com.tribalbattle.tribal_battle_api.game.entity.GameSharedReport;
import com.tribalbattle.tribal_battle_api.game.repository.GameReportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameSharedReportRepository;
import tools.jackson.databind.ObjectMapper;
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
    private final WordFilter wordFilter;
    private final SocialService social;
    private final GameTribeChatRepository chatRepository;
    private final GameTribeMemberRepository memberRepository;
    private final TribeChatLog chatLog;
    private final GameTribeRepository tribeRepository;
    private final GamePlayerRepository playerRepository;
    private final GameReportRepository reportRepository;
    private final GameSharedReportRepository sharedReportRepository;
    private final ObjectMapper objectMapper;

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
        return post(authorizationHeader, worldId, text, null);
    }

    @Transactional
    public ChatMessageResponse post(String authorizationHeader, UUID worldId, String text, Long quoteId) {
        GamePlayer me = player(authorizationHeader, worldId);
        GameTribeMember member = memberRepository.findById(me.getId())
                .orElseThrow(() -> GameException.conflict("CHAT_NO_TRIBE", "Entre numa tribo para usar o chat."));
        String body = clean(text);
        if (body.isEmpty()) {
            throw GameException.badRequest("CHAT_EMPTY", "Escreva alguma coisa.");
        }
        if (quoteId != null && chatRepository.findById(quoteId).filter(q -> q.getTribeId().equals(member.getTribeId())).isEmpty()) {
            throw GameException.notFound("CHAT_QUOTE_NOT_FOUND", "A mensagem citada não está no chat da tribo.");
        }
        GameTribeChatMessage line = write(me, member, body, null, quoteId);
        social.notifyMentions(member.getTribeId(), me, line.getBody(), "chat da tribo", "/?chat=1");
        return toResponses(List.of(line), me).get(0);
    }

    /**
     * Shares one of your reports with your tribe: a copy is kept for the tribe and a chat line
     * points to it, with your comment (or a default one).
     */
    @Transactional
    public ChatMessageResponse shareReport(String authorizationHeader, UUID reportId, String comment) {
        AppUser user = access.requireUser(authorizationHeader);
        GameReport report = reportRepository.findById(reportId)
                .orElseThrow(() -> GameException.notFound("REPORT_NOT_FOUND", "Relatório não encontrado."));
        GamePlayer me = access.requirePlayer(user, report.getWorldId());
        if (!report.getPlayerId().equals(me.getId())) {
            throw GameException.notFound("REPORT_NOT_FOUND", "Relatório não encontrado.");
        }
        GameTribeMember member = memberRepository.findById(me.getId())
                .orElseThrow(() -> GameException.conflict("CHAT_NO_TRIBE", "Entre numa tribo para compartilhar relatórios."));
        if (sharedReportRepository.existsByTribeIdAndSourceReportId(member.getTribeId(), report.getId())) {
            throw GameException.conflict("REPORT_ALREADY_SHARED", "Este relatório já foi compartilhado com a tribo.");
        }
        String body = clean(comment);
        if (body.isEmpty()) {
            body = "Compartilhou um relatório.";
        }
        checkCooldown(me);
        GameSharedReport shared = sharedReportRepository.save(GameSharedReport.builder()
                .tribeId(member.getTribeId())
                .sharedBy(me.getId())
                .sourceReportId(report.getId())
                .kind(report.getKind())
                .title(report.getTitle())
                .payload(report.getPayload())
                .eventAt(report.getEventAt())
                .sharedAt(access.now())
                .build());
        return toResponses(List.of(write(me, member, body, shared.getId(), null)), me).get(0);
    }

    /** A report shared in your tribe's chat. Only current members can open it. */
    @Transactional(readOnly = true)
    public SharedReportResponse sharedReport(String authorizationHeader, UUID worldId, UUID sharedId) {
        GamePlayer me = player(authorizationHeader, worldId);
        UUID tribeId = memberRepository.findById(me.getId()).map(GameTribeMember::getTribeId).orElse(null);
        GameSharedReport shared = sharedReportRepository.findById(sharedId)
                .filter(report -> report.getTribeId().equals(tribeId))
                .orElseThrow(() -> GameException.notFound("SHARED_REPORT_NOT_FOUND", "Relatório não encontrado na sua tribo."));
        String sharedBy = shared.getSharedBy() == null ? null
                : playerRepository.findById(shared.getSharedBy()).map(GamePlayer::getName).orElse(null);
        return new SharedReportResponse(shared.getId(), shared.getKind(), shared.getTitle(), shared.getEventAt(),
                objectMapper.readTree(shared.getPayload()), sharedBy, shared.getSharedAt());
    }

    private void checkCooldown(GamePlayer me) {
        Instant now = access.now();
        chatRepository.findFirstByPlayerIdOrderByIdDesc(me.getId())
                .filter(last -> last.getCreatedAt().plus(COOLDOWN).isAfter(now))
                .ifPresent(last -> {
                    throw GameException.conflict("CHAT_TOO_FAST", "Calma: espere um instante antes de mandar outra mensagem.");
                });
    }

    private GameTribeChatMessage write(GamePlayer me, GameTribeMember member, String body, UUID sharedReportId, Long quoteId) {
        if (sharedReportId == null) {
            checkCooldown(me);
        }
        GameTribeChatMessage saved = chatRepository.save(GameTribeChatMessage.builder()
                .tribeId(member.getTribeId())
                .playerId(me.getId())
                .body(wordFilter.clean(body))
                .createdAt(access.now())
                .sharedReportId(sharedReportId)
                .quoteId(quoteId)
                .build());
        // Your own line counts as read.
        member.setChatReadId(saved.getId());
        chatLog.announce(member.getTribeId());
        return saved;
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
        Map<UUID, GameSharedReport> reports = sharedReportRepository.findAllById(lines.stream()
                        .map(GameTribeChatMessage::getSharedReportId).filter(java.util.Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(GameSharedReport::getId, Function.identity()));
        var quotes = social.chatQuotes(lines.stream().map(GameTribeChatMessage::getQuoteId).toList());
        var reactions = social.reactions(lines.stream().map(l -> "CHAT:" + l.getId()).toList(), me.getId());
        return lines.stream().map(line -> {
            GamePlayer author = line.getPlayerId() == null ? null : authors.get(line.getPlayerId());
            GameSharedReport report = line.getSharedReportId() == null ? null : reports.get(line.getSharedReportId());
            return new ChatMessageResponse(line.getId(), line.getPlayerId(),
                    author == null ? null : author.getName(), line.getBody(), line.getPlayerId() == null,
                    me.getId().equals(line.getPlayerId()), line.getCreatedAt(),
                    report == null ? null : new SharedReportRef(report.getId(), report.getKind(), report.getTitle()),
                    line.getQuoteId() == null ? null : quotes.get(line.getQuoteId()),
                    reactions.getOrDefault("CHAT:" + line.getId(), List.of()));
        }).toList();
    }
}
