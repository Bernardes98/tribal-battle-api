package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.AbuseDtos.AbuseReportCreated;
import com.tribalbattle.tribal_battle_api.game.dto.AbuseDtos.AbuseReportRequest;
import com.tribalbattle.tribal_battle_api.game.entity.GameAbuseReport;
import com.tribalbattle.tribal_battle_api.game.entity.GameAbuseReport.Kind;
import com.tribalbattle.tribal_battle_api.game.entity.GameAbuseReport.Reason;
import com.tribalbattle.tribal_battle_api.game.entity.GameForumPost;
import com.tribalbattle.tribal_battle_api.game.entity.GameForumTopic;
import com.tribalbattle.tribal_battle_api.game.entity.GameMessage;
import com.tribalbattle.tribal_battle_api.game.entity.GameMessageThread;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeChatMessage;
import com.tribalbattle.tribal_battle_api.game.repository.GameAbuseReportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameForumPostRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameForumTopicRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameMessageParticipantRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameMessageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameMessageThreadRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeChatRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Players report what other players wrote: a private message, a tribe chat line, a forum post
 * or a profile. The text is copied into the report as it was, so the administrators see it
 * even if it is edited or deleted later. A player only reports what they can read.
 */
@Service
@RequiredArgsConstructor
public class AbuseReportService {

    /** Text shown in place of something the moderation removed. */
    public static final String REMOVED = "[removido pela moderação]";

    private final GameAccess access;
    private final GamePlayerRepository playerRepository;
    private final GameAbuseReportRepository reportRepository;
    private final GameMessageRepository messageRepository;
    private final GameMessageThreadRepository threadRepository;
    private final GameMessageParticipantRepository participantRepository;
    private final GameTribeChatRepository chatRepository;
    private final GameForumPostRepository postRepository;
    private final GameForumTopicRepository topicRepository;
    private final GameTribeMemberRepository memberRepository;

    private record Target(UUID playerId, String excerpt) {
    }

    @Transactional
    public AbuseReportCreated report(String authorizationHeader, UUID worldId, AbuseReportRequest request) {
        GamePlayer me = access.requirePlayer(access.requireUser(authorizationHeader), worldId);
        access.requireNotSitting();
        if (request == null || request.kind() == null || request.contentId() == null || request.reason() == null) {
            throw GameException.badRequest("ABUSE_INVALID", "Escolha o que denunciar e o motivo.");
        }
        Kind kind = parse(Kind.class, request.kind());
        Reason reason = parse(Reason.class, request.reason());
        String details = request.details() == null ? null : request.details().trim();
        if (details != null && details.length() > 500) {
            throw GameException.badRequest("ABUSE_DETAILS", "Explique em no máximo 500 caracteres.");
        }
        String contentId = request.contentId().trim();
        Target target = target(me, kind, contentId);
        if (target.playerId().equals(me.getId())) {
            throw GameException.badRequest("ABUSE_SELF", "Você não pode denunciar a si mesmo.");
        }
        if (reportRepository.existsByReporterPlayerIdAndKindAndContentIdAndStatus(me.getId(), kind, contentId, GameAbuseReport.Status.OPEN)) {
            throw GameException.conflict("ABUSE_DUPLICATE", "Você já denunciou isto. A administração vai analisar.");
        }
        String excerpt = target.excerpt() == null || target.excerpt().isBlank() ? "(sem texto)" : target.excerpt();
        reportRepository.save(GameAbuseReport.builder()
                .worldId(worldId)
                .reporterPlayerId(me.getId())
                .targetPlayerId(target.playerId())
                .kind(kind)
                .contentId(contentId)
                .excerpt(excerpt.length() > 2000 ? excerpt.substring(0, 2000) : excerpt)
                .reason(reason)
                .details(details == null || details.isEmpty() ? null : details)
                .status(GameAbuseReport.Status.OPEN)
                .createdAt(access.now())
                .build());
        return new AbuseReportCreated("Denúncia enviada. Obrigado: a administração vai analisar.");
    }

    private Target target(GamePlayer me, Kind kind, String contentId) {
        return switch (kind) {
            case MESSAGE -> {
                GameMessage message = messageRepository.findById(uuid(contentId)).orElseThrow(AbuseReportService::notFound);
                GameMessageThread thread = threadRepository.findById(message.getThreadId()).orElseThrow(AbuseReportService::notFound);
                if (!thread.getWorldId().equals(me.getWorldId())
                        || participantRepository.findByThreadIdAndPlayerId(thread.getId(), me.getId()).isEmpty()) {
                    throw notFound();
                }
                yield new Target(message.getAuthorPlayerId(), message.getBody());
            }
            case TRIBE_CHAT -> {
                long id;
                try {
                    id = Long.parseLong(contentId);
                } catch (NumberFormatException exception) {
                    throw notFound();
                }
                GameTribeChatMessage line = chatRepository.findById(id).orElseThrow(AbuseReportService::notFound);
                if (line.getPlayerId() == null || !inTribe(me, line.getTribeId())) {
                    throw notFound();
                }
                yield new Target(line.getPlayerId(), line.getBody());
            }
            case FORUM_POST -> {
                GameForumPost post = postRepository.findById(uuid(contentId)).orElseThrow(AbuseReportService::notFound);
                GameForumTopic topic = topicRepository.findById(post.getTopicId()).orElseThrow(AbuseReportService::notFound);
                if (!inTribe(me, topic.getTribeId())) {
                    throw notFound();
                }
                yield new Target(post.getAuthorPlayerId(), topic.getTitle() + ": " + post.getBody());
            }
            case PROFILE -> {
                GamePlayer player = playerRepository.findById(uuid(contentId))
                        .filter(p -> p.getWorldId().equals(me.getWorldId()))
                        .orElseThrow(AbuseReportService::notFound);
                yield new Target(player.getId(), profileText(player));
            }
        };
    }

    public static String profileText(GamePlayer player) {
        StringBuilder text = new StringBuilder("Nome: ").append(player.getName());
        if (player.getMotto() != null && !player.getMotto().isBlank()) {
            text.append("\nLema: ").append(player.getMotto());
        }
        if (player.getAbout() != null && !player.getAbout().isBlank()) {
            text.append("\nSobre: ").append(player.getAbout());
        }
        return text.toString();
    }

    private boolean inTribe(GamePlayer me, UUID tribeId) {
        return memberRepository.findById(me.getId()).filter(m -> m.getTribeId().equals(tribeId)).isPresent();
    }

    private static UUID uuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw notFound();
        }
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value.trim().toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw GameException.badRequest("ABUSE_INVALID", "Denúncia inválida.");
        }
    }

    private static GameException notFound() {
        return GameException.notFound("ABUSE_CONTENT_NOT_FOUND", "Não encontramos o que você quer denunciar.");
    }
}
