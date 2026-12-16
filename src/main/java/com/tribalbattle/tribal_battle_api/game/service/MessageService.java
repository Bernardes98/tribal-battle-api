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
    private final GamePlayerRepository playerRepository;
    private final GameReportRepository reportRepository;
    private final GameMessageThreadRepository threadRepository;
    private final GameMessageParticipantRepository participantRepository;
    private final GameMessageRepository messageRepository;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameForumTopicRepository topicRepository;
    private final GameForumPostRepository postRepository;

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
                        isUnread(byThread.get(thread.getId()), thread)))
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
        Instant now = access.now();
        GameMessageThread thread = threadRepository.save(GameMessageThread.builder()
                .worldId(worldId)
                .subject(request.subject().trim())
                .createdAt(now)
                .lastMessageAt(now)
                .build());
        participantRepository.save(participant(thread, me.getId(), now));
        recipients.keySet().forEach(id -> participantRepository.save(participant(thread, id, null)));
        messageRepository.save(GameMessage.builder()
                .threadId(thread.getId())
                .authorPlayerId(me.getId())
                .body(request.body().trim())
                .createdAt(now)
                .build());
        return threadOf(thread);
    }

    /** Opening a conversation marks it read. */
    @Transactional
    public ThreadResponse thread(String authorizationHeader, UUID threadId) {
        Membership membership = membership(authorizationHeader, threadId);
        membership.participant().setLastReadAt(access.now());
        participantRepository.save(membership.participant());
        return threadOf(membership.thread());
    }

    @Transactional
    public ThreadResponse reply(String authorizationHeader, UUID threadId, String body) {
        Membership membership = membership(authorizationHeader, threadId);
        Instant now = access.now();
        GameMessageThread thread = membership.thread();
        messageRepository.save(GameMessage.builder()
                .threadId(thread.getId())
                .authorPlayerId(membership.participant().getPlayerId())
                .body(body.trim())
                .createdAt(now)
                .build());
        thread.setLastMessageAt(now);
        threadRepository.save(thread);
        // A new message brings the conversation back for everyone who archived it.
        for (GameMessageParticipant participant : participantRepository.findAllByThreadId(thread.getId())) {
            participant.setArchived(false);
            if (participant.getId().equals(membership.participant().getId())) {
                participant.setLastReadAt(now);
            }
            participantRepository.save(participant);
        }
        return threadOf(thread);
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
                .title(request.title().trim())
                .authorPlayerId(member.player().getId())
                .createdAt(now)
                .lastPostAt(now)
                .build());
        postRepository.save(GameForumPost.builder()
                .topicId(topic.getId())
                .authorPlayerId(member.player().getId())
                .body(request.body().trim())
                .createdAt(now)
                .build());
        return topicOf(topic, member);
    }

    @Transactional(readOnly = true)
    public TopicResponse topic(String authorizationHeader, UUID topicId) {
        GameForumTopic topic = requireTopic(topicId);
        return topicOf(topic, forumMember(authorizationHeader, topic.getTribeId()));
    }

    @Transactional
    public TopicResponse post(String authorizationHeader, UUID topicId, String body) {
        GameForumTopic topic = requireTopic(topicId);
        ForumMember member = forumMember(authorizationHeader, topic.getTribeId());
        Instant now = access.now();
        postRepository.save(GameForumPost.builder()
                .topicId(topic.getId())
                .authorPlayerId(member.player().getId())
                .body(body.trim())
                .createdAt(now)
                .build());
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

    private static boolean canDelete(GameForumTopic topic, ForumMember member) {
        return member.member().canManage() || topic.getAuthorPlayerId().equals(member.player().getId());
    }

    private ThreadResponse threadOf(GameMessageThread thread) {
        List<GameMessageParticipant> participants = participantRepository.findAllByThreadId(thread.getId());
        List<GameMessage> messages = messageRepository.findAllByThreadIdOrderByCreatedAtAsc(thread.getId());
        Map<UUID, GamePlayer> players = players(java.util.stream.Stream.concat(
                participants.stream().map(GameMessageParticipant::getPlayerId),
                messages.stream().map(GameMessage::getAuthorPlayerId)).collect(Collectors.toSet()));
        return new ThreadResponse(
                thread.getId(),
                thread.getSubject(),
                refs(participants, players),
                messages.stream()
                        .map(m -> new MessageResponse(m.getId(), ref(m.getAuthorPlayerId(), players), m.getBody(), m.getCreatedAt()))
                        .toList()
        );
    }

    private TopicResponse topicOf(GameForumTopic topic, ForumMember member) {
        List<GameForumPost> posts = postRepository.findAllByTopicIdOrderByCreatedAtAsc(topic.getId());
        Map<UUID, GamePlayer> players = players(java.util.stream.Stream.concat(
                java.util.stream.Stream.of(topic.getAuthorPlayerId()),
                posts.stream().map(GameForumPost::getAuthorPlayerId)).collect(Collectors.toSet()));
        return new TopicResponse(
                topic.getId(),
                topic.getTribeId(),
                topic.getTitle(),
                ref(topic.getAuthorPlayerId(), players),
                posts.stream()
                        .map(p -> new MessageResponse(p.getId(), ref(p.getAuthorPlayerId(), players), p.getBody(), p.getCreatedAt()))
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
