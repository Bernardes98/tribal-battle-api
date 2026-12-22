package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.SocialDtos;
import com.tribalbattle.tribal_battle_api.game.dto.SocialDtos.QuoteRef;
import com.tribalbattle.tribal_battle_api.game.dto.SocialDtos.ReactResponse;
import com.tribalbattle.tribal_battle_api.game.dto.SocialDtos.ReactionCount;
import com.tribalbattle.tribal_battle_api.game.entity.GameForumPost;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameReaction;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeChatMessage;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.repository.GameForumPostRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameForumTopicRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameReactionRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeChatRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.push.PushKind;
import com.tribalbattle.tribal_battle_api.push.PushService;
import com.tribalbattle.tribal_battle_api.realtime.RealtimeHub;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Mentions, reactions and quotes in the tribe chat and forum. A mention is "@" followed by a tribe
 * member's name; the member gets a live alert and a push notification.
 */
@Service
@RequiredArgsConstructor
public class SocialService {

    static final int EXCERPT = 120;

    private final GameAccess access;
    private final GameReactionRepository reactionRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GamePlayerRepository playerRepository;
    private final GameTribeChatRepository chatRepository;
    private final GameForumPostRepository postRepository;
    private final GameForumTopicRepository topicRepository;
    private final RealtimeHub realtime;
    private final TribeChatLog chatLog;
    private final PushService push;

    // ------------------------------------------------------------ mentions

    /** Tribe members named with "@Name" in {@code text}, longest names first, never the author. */
    public List<GamePlayer> mentioned(UUID tribeId, UUID authorId, String text) {
        if (text == null || text.indexOf('@') < 0) {
            return List.of();
        }
        String lower = text.toLowerCase(Locale.ROOT);
        List<UUID> ids = memberRepository.findAllByTribeId(tribeId).stream().map(GameTribeMember::getPlayerId).toList();
        List<GamePlayer> members = new ArrayList<>(playerRepository.findAllById(ids));
        members.sort(Comparator.comparingInt((GamePlayer p) -> p.getName().length()).reversed());
        List<GamePlayer> found = new ArrayList<>();
        for (GamePlayer member : members) {
            if (member.getId().equals(authorId)) {
                continue;
            }
            String token = "@" + member.getName().toLowerCase(Locale.ROOT);
            int at = lower.indexOf(token);
            while (at >= 0) {
                int end = at + token.length();
                if (end == lower.length() || !Character.isLetterOrDigit(lower.charAt(end))) {
                    found.add(member);
                    break;
                }
                at = lower.indexOf(token, at + 1);
            }
        }
        return found;
    }

    /** Alerts each mentioned member: live in the game, and with a push notification. */
    public void notifyMentions(UUID tribeId, GamePlayer author, String text, String where, String url) {
        List<GamePlayer> named = mentioned(tribeId, author.getId(), text);
        if (named.isEmpty()) {
            return;
        }
        String excerpt = excerpt(text);
        realtime.toPlayers(named.stream().map(GamePlayer::getId).toList(), "mention",
                Map.of("from", author.getName(), "where", where, "text", excerpt, "url", url));
        push.notifyAll(named.stream().map(GamePlayer::getUserId).toList(), PushKind.MESSAGE,
                author.getName() + " mencionou você", excerpt, url);
    }

    // ------------------------------------------------------------ reactions

    @Transactional
    public ReactResponse react(String authorizationHeader, UUID worldId, SocialDtos.ReactRequest request) {
        GamePlayer me = access.requirePlayer(access.requireUser(authorizationHeader), worldId);
        access.requireNotSitting();
        String code = request == null || request.code() == null ? "" : request.code().trim().toUpperCase(Locale.ROOT);
        if (!SocialDtos.REACTIONS.contains(code)) {
            throw GameException.badRequest("REACTION_INVALID", "Reação inválida.");
        }
        UUID tribeId = memberRepository.findById(me.getId()).map(GameTribeMember::getTribeId)
                .orElseThrow(() -> GameException.conflict("CHAT_NO_TRIBE", "Entre numa tribo para reagir."));
        String target = request.target() == null ? "" : request.target().trim();
        if (!tribeId.equals(tribeOf(target))) {
            throw GameException.notFound("REACTION_TARGET_NOT_FOUND", "Mensagem não encontrada.");
        }
        reactionRepository.findByTargetAndPlayerIdAndCode(target, me.getId(), code).ifPresentOrElse(
                reactionRepository::delete,
                () -> reactionRepository.save(GameReaction.builder()
                        .tribeId(tribeId).target(target).playerId(me.getId()).code(code).createdAt(access.now()).build()));
        reactionRepository.flush();
        if (target.startsWith("CHAT:")) {
            chatLog.announce(tribeId);
        }
        return new ReactResponse(target, reactions(List.of(target), me.getId()).getOrDefault(target, List.of()));
    }

    /** The tribe a reaction target belongs to, or null when it does not exist. */
    private UUID tribeOf(String target) {
        try {
            if (target.startsWith("CHAT:")) {
                return chatRepository.findById(Long.parseLong(target.substring(5))).map(GameTribeChatMessage::getTribeId).orElse(null);
            }
            if (target.startsWith("FORUM:")) {
                return postRepository.findById(UUID.fromString(target.substring(6)))
                        .flatMap(post -> topicRepository.findById(post.getTopicId()))
                        .map(topic -> topic.getTribeId()).orElse(null);
            }
        } catch (IllegalArgumentException e) {
            return null;
        }
        return null;
    }

    /** Reaction counts per target, in the fixed reaction order. */
    public Map<String, List<ReactionCount>> reactions(Collection<String> targets, UUID viewerId) {
        if (targets.isEmpty()) {
            return Map.of();
        }
        List<GameReaction> rows = reactionRepository.findAllByTargetIn(targets);
        Map<UUID, String> names = playerRepository.findAllById(rows.stream().map(GameReaction::getPlayerId).distinct().toList())
                .stream().collect(Collectors.toMap(GamePlayer::getId, GamePlayer::getName));
        Map<String, List<ReactionCount>> out = new LinkedHashMap<>();
        rows.stream().collect(Collectors.groupingBy(GameReaction::getTarget)).forEach((target, list) -> {
            Map<String, List<GameReaction>> byCode = list.stream().collect(Collectors.groupingBy(GameReaction::getCode));
            out.put(target, SocialDtos.REACTIONS.stream().filter(byCode::containsKey).map(c -> {
                List<GameReaction> r = byCode.get(c);
                return new ReactionCount(c, r.size(), r.stream().anyMatch(x -> x.getPlayerId().equals(viewerId)),
                        r.stream().map(x -> names.getOrDefault(x.getPlayerId(), "?")).toList());
            }).toList());
        });
        return out;
    }

    // ------------------------------------------------------------ quotes

    public Map<Long, QuoteRef> chatQuotes(Collection<Long> ids) {
        Set<Long> wanted = ids.stream().filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        if (wanted.isEmpty()) {
            return Map.of();
        }
        List<GameTribeChatMessage> lines = chatRepository.findAllById(wanted);
        Map<UUID, String> names = names(lines.stream().map(GameTribeChatMessage::getPlayerId).toList());
        return lines.stream().collect(Collectors.toMap(GameTribeChatMessage::getId,
                l -> new QuoteRef(String.valueOf(l.getId()), l.getPlayerId() == null ? null : names.get(l.getPlayerId()), excerpt(l.getBody()))));
    }

    public Map<UUID, QuoteRef> forumQuotes(Collection<UUID> ids) {
        Set<UUID> wanted = ids.stream().filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        if (wanted.isEmpty()) {
            return Map.of();
        }
        List<GameForumPost> posts = postRepository.findAllById(wanted);
        Map<UUID, String> names = names(posts.stream().map(GameForumPost::getAuthorPlayerId).toList());
        return posts.stream().collect(Collectors.toMap(GameForumPost::getId,
                p -> new QuoteRef(p.getId().toString(), names.get(p.getAuthorPlayerId()), excerpt(p.getBody()))));
    }

    private Map<UUID, String> names(List<UUID> ids) {
        return playerRepository.findAllById(ids.stream().filter(java.util.Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(GamePlayer::getId, GamePlayer::getName, (a, b) -> a, () -> new java.util.HashMap<>()));
    }

    static String excerpt(String text) {
        String flat = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        return flat.length() <= EXCERPT ? flat : flat.substring(0, EXCERPT - 1) + "…";
    }
}
