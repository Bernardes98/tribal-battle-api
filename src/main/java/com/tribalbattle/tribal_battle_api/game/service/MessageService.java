package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.MessageResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.NewThreadRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.NewTopicRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.PlayerRef;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.ThreadListResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.ThreadResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.ThreadSummary;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.TopicResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.TopicSummary;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.UnreadResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameForumPost;
import com.tribalbattle.tribal_battle_api.game.entity.GameForumTopic;
import com.tribalbattle.tribal_battle_api.game.entity.GameMessage;
import com.tribalbattle.tribal_battle_api.game.entity.GameMessageParticipant;
import com.tribalbattle.tribal_battle_api.game.entity.GameMessageThread;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.repository.GameForumPostRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameForumTopicRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameMessageParticipantRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameMessageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameMessageThreadRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameReportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Private conversations between players and the tribes' internal forums.
 */
@Service
@RequiredArgsConstructor
public class MessageService {

    private final GameAccess access;
    private final WordFilter wordFilter;
    private final GamePlayerRepository playerRepository;
    private final GameReportRepository reportRepository;
    private final GameMessageThreadRepository threadRepository;
    private final GameMessageParticipantRepository participantRepository;
    private final GameMessageRepository messageRepository;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameForumTopicRepository topicRepository;
    private final GameForumPostRepository postRepository;
    private final com.tribalbattle.tribal_battle_api.game.repository.GamePlayerBlockRepository blockRepository;
    private final TribePermissions permissions;
    private final com.tribalbattle.tribal_battle_api.push.PushService push;
    private final SocialService social;
    private final com.tribalbattle.tribal_battle_api.realtime.RealtimeHub realtime;

    // ------------------------------------------------------------ messages

    @Transactional(readOnly = true)
    public UnreadResponse unread(String authorizationHeader, UUID worldId) {
        GamePlayer me = me(authorizationHeader, worldId);
        return new UnreadResponse(
                participantRepository.countUnread(me.getId()),
                reportRepository.countByPlayerIdAndReadAtIsNull(me.getId())
        );
    }

    @Transactional(readOnly = true)
    public ThreadListResponse threads(String authorizationHeader, UUID worldId) {
        GamePlayer me = me(authorizationHeader, worldId);
        List<GameMessageParticipant> mine = participantRepository.findAllByPlayerIdAndArchivedFalse(me.getId());
        Map<UUID, GameMessageParticipant> byThread = mine.stream()
                .collect(Collectors.toMap(GameMessageParticipant::getThreadId, Function.identity()));
        List<GameMessageThread> threads = threadRepository.findAllById(byThread.keySet());
        Map<UUID, List<GameMessageParticipant>> participants = participantRepository
                .findAllByThreadIdIn(byThread.keySet()).stream()
                .collect(Collectors.groupingBy(GameMessageParticipant::getThreadId));
        Map<UUID, GamePlayer> players = players(participants.values().stream()
                .flatMap(List::stream)
                .map(GameMessageParticipant::getPlayerId)
                .collect(Collectors.toSet()));

        List<ThreadSummary> summaries = threads.stream()
                .sorted(Comparator.comparing(GameMessageThread::getLastMessageAt).reversed())
                .map(thread -> new ThreadSummary(
                        thread.getId(),
                        thread.getSubject(),
                        refs(participants.getOrDefault(thread.getId(), List.of()), players),
                        thread.getLastMessageAt(),
                        isUnread(byThread.get(thread.getId()), thread),
                        thread.isCircular(),
                        thread.getTribeTag()))
                .toList();
        long unread = summaries.stream().filter(ThreadSummary::unread).count();
        return new ThreadListResponse(unread, summaries);
    }

    @Transactional
    public ThreadResponse create(String authorizationHeader, UUID worldId, NewThreadRequest request) {
        GamePlayer me = me(authorizationHeader, worldId);
        Map<UUID, GamePlayer> recipients = new LinkedHashMap<>();
        for (String name : request.to()) {
            GamePlayer player = playerRepository.findByWorldIdAndNameIgnoreCase(worldId, name.trim())
                    .orElseThrow(() -> GameException.notFound("PLAYER_NOT_FOUND", "Jogador não encontrado: " + name.trim()));
            if (!player.getId().equals(me.getId())) {
                recipients.put(player.getId(), player);
            }
        }
        if (recipients.isEmpty()) {
            throw GameException.badRequest("NO_RECIPIENTS", "Escolha ao menos um destinatário além de você.");
        }
        for (GamePlayer recipient : recipients.values()) {
            if (blockRepository.existsByPlayerIdAndBlockedId(me.getId(), recipient.getId())) {
                throw GameException.conflict("MESSAGE_YOU_BLOCKED",
                        "Você bloqueou " + recipient.getName() + ". Desbloqueie para enviar a mensagem.");
            }
            if (blockRepository.existsByPlayerIdAndBlockedId(recipient.getId(), me.getId())) {
                throw GameException.conflict("MESSAGE_BLOCKED", recipient.getName() + " não aceita mensagens suas.");
            }
        }
        Instant now = access.now();
        GameMessageThread thread = threadRepository.save(GameMessageThread.builder()
                .worldId(worldId)
                .subject(wordFilter.clean(request.subject().trim()))
                .createdAt(now)
                .lastMessageAt(now)
                .build());
        participantRepository.save(participant(thread, me.getId(), now));
        recipients.keySet().forEach(id -> participantRepository.save(participant(thread, id, null)));
        messageRepository.save(GameMessage.builder()
                .threadId(thread.getId())
                .authorPlayerId(me.getId())
                .body(wordFilter.clean(request.body().trim()))
                .createdAt(now)
                .build());
        notifyPlayers(recipients.keySet(), me.getName(), thread.getSubject(), worldId);
        return threadOf(thread, me.getId());
    }

    /** A leader writes to every member of the tribe at once. Members cannot reply to it. */
    @Transactional
    public ThreadResponse circular(String authorizationHeader, UUID tribeId, String subject, String body) {
        ForumMember member = forumMember(authorizationHeader, tribeId);
        permissions.require(member.member(), com.tribalbattle.tribal_battle_api.game.rules.TribePermission.CIRCULAR);
        UUID me = member.player().getId();
        List<UUID> others = memberRepository.findAllByTribeId(tribeId).stream()
                .map(GameTribeMember::getPlayerId)
                .filter(id -> !id.equals(me))
                .toList();
        Set<UUID> blockedMe = blockRepository.findAllByPlayerIdInAndBlockedId(others, me).stream()
                .map(com.tribalbattle.tribal_battle_api.game.entity.GamePlayerBlock::getPlayerId)
                .collect(Collectors.toSet());
        List<UUID> recipients = others.stream().filter(id -> !blockedMe.contains(id)).toList();
        if (recipients.isEmpty()) {
            throw GameException.badRequest("NO_RECIPIENTS", "Não há outros membros na tribo para receber a circular.");
        }
        Instant now = access.now();
        GameMessageThread thread = threadRepository.save(GameMessageThread.builder()
                .worldId(member.tribe().getWorldId())
                .subject(wordFilter.clean(subject.trim()))
                .createdAt(now)
                .lastMessageAt(now)
                .circular(true)
                .tribeTag(member.tribe().getTag())
                .build());
        participantRepository.save(participant(thread, me, now));
        recipients.forEach(id -> participantRepository.save(participant(thread, id, null)));
        messageRepository.save(GameMessage.builder()
                .threadId(thread.getId())
                .authorPlayerId(me)
                .body(wordFilter.clean(body.trim()))
                .createdAt(now)
                .build());
        notifyPlayers(recipients, member.player().getName() + " (circular da tribo)", thread.getSubject(), member.tribe().getWorldId());
        return threadOf(thread, me);
    }

    /** Opening a conversation marks it read. */
    @Transactional
    public ThreadResponse thread(String authorizationHeader, UUID threadId) {
        Membership membership = membership(authorizationHeader, threadId);
        membership.participant().setLastReadAt(access.now());
        participantRepository.save(membership.participant());
        return threadOf(membership.thread(), membership.participant().getPlayerId());
    }

    @Transactional
    public ThreadResponse reply(String authorizationHeader, UUID threadId, String body) {
        Membership membership = membership(authorizationHeader, threadId);
        Instant now = access.now();
        GameMessageThread thread = membership.thread();
        if (thread.isCircular()) {
            throw GameException.conflict("CIRCULAR_NO_REPLY", "Circulares da tribo não recebem respostas. Escreva uma mensagem ao líder.");
        }
        UUID author = membership.participant().getPlayerId();
        List<GameMessageParticipant> everyone = participantRepository.findAllByThreadId(thread.getId());
        Set<UUID> blockers = blockRepository.findAllByPlayerIdInAndBlockedId(
                        everyone.stream().map(GameMessageParticipant::getPlayerId).toList(), author).stream()
                .map(com.tribalbattle.tribal_battle_api.game.entity.GamePlayerBlock::getPlayerId)
                .collect(Collectors.toSet());
        Instant previous = thread.getLastMessageAt();
        messageRepository.save(GameMessage.builder()
                .threadId(thread.getId())
                .authorPlayerId(membership.participant().getPlayerId())
                .body(wordFilter.clean(body.trim()))
                .createdAt(now)
                .build());
        thread.setLastMessageAt(now);
        threadRepository.save(thread);
        // A new message brings the conversation back for everyone who archived it,
        // except those who blocked the author: for them it stays as it was, and read.
        for (GameMessageParticipant participant : everyone) {
            if (participant.getId().equals(membership.participant().getId())) {
                participant.setArchived(false);
                participant.setLastReadAt(now);
            } else if (blockers.contains(participant.getPlayerId())) {
                if (participant.getLastReadAt() != null && !participant.getLastReadAt().isBefore(previous)) {
                    participant.setLastReadAt(now);
                }
            } else {
                participant.setArchived(false);
            }
            participantRepository.save(participant);
        }
        notifyPlayers(everyone.stream().map(GameMessageParticipant::getPlayerId)
                        .filter(id -> !id.equals(author) && !blockers.contains(id)).toList(),
                playerRepository.findById(author).map(GamePlayer::getName).orElse("Alguém"), thread.getSubject(), thread.getWorldId());
        return threadOf(thread, author);
    }

    private void notifyPlayers(java.util.Collection<UUID> playerIds, String from, String subject, UUID worldId) {
        realtime.toPlayers(playerIds, "message", java.util.Map.of("worldId", worldId));
        List<UUID> users = playerRepository.findAllById(playerIds).stream().map(GamePlayer::getUserId).distinct().toList();
        push.notifyAll(users, com.tribalbattle.tribal_battle_api.push.PushKind.MESSAGE,
                "Mensagem de " + from, subject, "/mundo/" + worldId + "?ir=mensagens");
    }

    @Transactional
    public void archive(String authorizationHeader, UUID threadId) {
        Membership membership = membership(authorizationHeader, threadId);
        membership.participant().setArchived(true);
        membership.participant().setLastReadAt(access.now());
        participantRepository.save(membership.participant());
    }

    // --------------------------------------------------------------- forum

    @Transactional(readOnly = true)
    public List<TopicSummary> topics(String authorizationHeader, UUID tribeId) {
        ForumMember member = forumMember(authorizationHeader, tribeId);
        List<GameForumTopic> topics = topicRepository.findAllByTribeIdOrderByLastPostAtDesc(member.tribe().getId());
        Map<UUID, GamePlayer> players = players(topics.stream().map(GameForumTopic::getAuthorPlayerId).collect(Collectors.toSet()));
        return topics.stream()
                .map(topic -> new TopicSummary(
                        topic.getId(),
                        topic.getTitle(),
                        ref(topic.getAuthorPlayerId(), players),
                        topic.getCreatedAt(),
                        topic.getLastPostAt(),
                        postRepository.countByTopicId(topic.getId())))
                .toList();
    }

    @Transactional
    public TopicResponse createTopic(String authorizationHeader, UUID tribeId, NewTopicRequest request) {
        ForumMember member = forumMember(authorizationHeader, tribeId);
        Instant now = access.now();
        GameForumTopic topic = topicRepository.save(GameForumTopic.builder()
                .tribeId(member.tribe().getId())
                .title(wordFilter.clean(request.title().trim()))
                .authorPlayerId(member.player().getId())
                .createdAt(now)
                .lastPostAt(now)
                .build());
        GameForumPost first = postRepository.save(GameForumPost.builder()
                .topicId(topic.getId())
                .authorPlayerId(member.player().getId())
                .body(wordFilter.clean(request.body().trim()))
                .createdAt(now)
                .build());
        social.notifyMentions(topic.getTribeId(), member.player(), first.getBody(), "fórum: " + topic.getTitle(),
                "/?forum=" + topic.getId());
        return topicOf(topic, member);
    }

    @Transactional(readOnly = true)
    public TopicResponse topic(String authorizationHeader, UUID topicId) {
        GameForumTopic topic = requireTopic(topicId);
        return topicOf(topic, forumMember(authorizationHeader, topic.getTribeId()));
    }

    @Transactional
    public TopicResponse post(String authorizationHeader, UUID topicId, String body) {
        return post(authorizationHeader, topicId, body, null);
    }

    @Transactional
    public TopicResponse post(String authorizationHeader, UUID topicId, String body, UUID quoteId) {
        GameForumTopic topic = requireTopic(topicId);
        ForumMember member = forumMember(authorizationHeader, topic.getTribeId());
        if (quoteId != null && postRepository.findById(quoteId).filter(q -> q.getTopicId().equals(topic.getId())).isEmpty()) {
            throw GameException.notFound("FORUM_QUOTE_NOT_FOUND", "A mensagem citada não está neste tópico.");
        }
        Instant now = access.now();
        GameForumPost saved = postRepository.save(GameForumPost.builder()
                .topicId(topic.getId())
                .authorPlayerId(member.player().getId())
                .body(wordFilter.clean(body.trim()))
                .createdAt(now)
                .quotePostId(quoteId)
                .build());
        social.notifyMentions(topic.getTribeId(), member.player(), saved.getBody(), "fórum: " + topic.getTitle(),
                "/?forum=" + topic.getId());
        topic.setLastPostAt(now);
        topicRepository.save(topic);
        return topicOf(topic, member);
    }

    @Transactional
    public void deleteTopic(String authorizationHeader, UUID topicId) {
        GameForumTopic topic = requireTopic(topicId);
        ForumMember member = forumMember(authorizationHeader, topic.getTribeId());
        if (!canDelete(topic, member)) {
            throw GameException.conflict("TRIBE_NOT_LEADER",
                    "Só o autor ou a liderança pode apagar o tópico.");
        }
        postRepository.deleteAllByTopicId(topic.getId());
        topicRepository.delete(topic);
    }

    /** Called when a tribe is disbanded. */
    @Transactional
    public void deleteForum(UUID tribeId) {
        for (GameForumTopic topic : topicRepository.findAllByTribeIdOrderByLastPostAtDesc(tribeId)) {
            postRepository.deleteAllByTopicId(topic.getId());
            topicRepository.delete(topic);
        }
    }

    // ------------------------------------------------------------- helpers

    private record Membership(GameMessageThread thread, GameMessageParticipant participant) {
    }

    private record ForumMember(GamePlayer player, GameTribe tribe, GameTribeMember member) {
    }

    private Membership membership(String authorizationHeader, UUID threadId) {
        AppUser user = access.requireUser(authorizationHeader);
        GameMessageThread thread = threadRepository.findById(threadId).orElseThrow(MessageService::threadNotFound);
        GamePlayer me = access.requirePlayer(user, thread.getWorldId());
        GameMessageParticipant participant = participantRepository.findByThreadIdAndPlayerId(threadId, me.getId())
                .orElseThrow(MessageService::threadNotFound);
        return new Membership(thread, participant);
    }

    private ForumMember forumMember(String authorizationHeader, UUID tribeId) {
        AppUser user = access.requireUser(authorizationHeader);
        GameTribe tribe = tribeRepository.findById(tribeId)
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_FOUND", "Tribo não encontrada."));
        GamePlayer me = access.requirePlayer(user, tribe.getWorldId());
        GameTribeMember member = memberRepository.findById(me.getId())
                .filter(m -> m.getTribeId().equals(tribeId))
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_MEMBER",
                        "O fórum é só para membros da tribo."));
        return new ForumMember(me, tribe, member);
    }

    private GameForumTopic requireTopic(UUID topicId) {
        return topicRepository.findById(topicId)
                .orElseThrow(() -> GameException.notFound("TOPIC_NOT_FOUND", "Tópico não encontrado."));
    }

    private boolean canDelete(GameForumTopic topic, ForumMember member) {
        return permissions.has(member.member(), com.tribalbattle.tribal_battle_api.game.rules.TribePermission.FORUM) || topic.getAuthorPlayerId().equals(member.player().getId());
    }

    private ThreadResponse threadOf(GameMessageThread thread, UUID viewerId) {
        List<GameMessageParticipant> participants = participantRepository.findAllByThreadId(thread.getId());
        Set<UUID> blocked = blockRepository.findAllByPlayerIdOrderByCreatedAtDesc(viewerId).stream()
                .map(com.tribalbattle.tribal_battle_api.game.entity.GamePlayerBlock::getBlockedId)
                .collect(Collectors.toSet());
        List<GameMessage> all = messageRepository.findAllByThreadIdOrderByCreatedAtAsc(thread.getId());
        List<GameMessage> messages = all.stream().filter(m -> !blocked.contains(m.getAuthorPlayerId())).toList();
        Map<UUID, GamePlayer> players = players(java.util.stream.Stream.concat(
                participants.stream().map(GameMessageParticipant::getPlayerId),
                messages.stream().map(GameMessage::getAuthorPlayerId)).collect(Collectors.toSet()));
        return new ThreadResponse(
                thread.getId(),
                thread.getSubject(),
                refs(participants, players),
                messages.stream()
                        .map(m -> new MessageResponse(m.getId(), ref(m.getAuthorPlayerId(), players), m.getBody(), m.getCreatedAt()))
                        .toList(),
                thread.isCircular(),
                thread.getTribeTag(),
                !thread.isCircular(),
                all.size() - messages.size()
        );
    }

    private TopicResponse topicOf(GameForumTopic topic, ForumMember member) {
        List<GameForumPost> posts = postRepository.findAllByTopicIdOrderByCreatedAtAsc(topic.getId());
        Map<UUID, GamePlayer> players = players(java.util.stream.Stream.concat(
                java.util.stream.Stream.of(topic.getAuthorPlayerId()),
                posts.stream().map(GameForumPost::getAuthorPlayerId)).collect(Collectors.toSet()));
        var quotes = social.forumQuotes(posts.stream().map(GameForumPost::getQuotePostId).toList());
        var reactions = social.reactions(posts.stream().map(p -> "FORUM:" + p.getId()).toList(), member.player().getId());
        return new TopicResponse(
                topic.getId(),
                topic.getTribeId(),
                topic.getTitle(),
                ref(topic.getAuthorPlayerId(), players),
                posts.stream()
                        .map(p -> new MessageResponse(p.getId(), ref(p.getAuthorPlayerId(), players), p.getBody(), p.getCreatedAt(),
                                p.getQuotePostId() == null ? null : quotes.get(p.getQuotePostId()),
                                reactions.getOrDefault("FORUM:" + p.getId(), List.of())))
                        .toList(),
                canDelete(topic, member)
        );
    }

    private static boolean isUnread(GameMessageParticipant participant, GameMessageThread thread) {
        return participant.getLastReadAt() == null || participant.getLastReadAt().isBefore(thread.getLastMessageAt());
    }

    private static GameMessageParticipant participant(GameMessageThread thread, UUID playerId, Instant readAt) {
        return GameMessageParticipant.builder()
                .threadId(thread.getId())
                .playerId(playerId)
                .lastReadAt(readAt)
                .archived(false)
                .build();
    }

    private Map<UUID, GamePlayer> players(Set<UUID> ids) {
        return playerRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
    }

    private static List<PlayerRef> refs(Collection<GameMessageParticipant> participants, Map<UUID, GamePlayer> players) {
        return participants.stream().map(p -> ref(p.getPlayerId(), players)).toList();
    }

    private static PlayerRef ref(UUID playerId, Map<UUID, GamePlayer> players) {
        GamePlayer player = players.get(playerId);
        return new PlayerRef(playerId, player == null ? "?" : player.getName());
    }

    private GamePlayer me(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        access.requireWorld(worldId);
        return access.requirePlayer(user, worldId);
    }

    private static GameException threadNotFound() {
        return GameException.notFound("THREAD_NOT_FOUND", "Conversa não encontrada.");
    }
}
