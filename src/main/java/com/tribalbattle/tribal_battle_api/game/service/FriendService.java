package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.FriendDtos.Friend;
import com.tribalbattle.tribal_battle_api.game.dto.FriendDtos.FriendStatus;
import com.tribalbattle.tribal_battle_api.game.dto.FriendDtos.FriendsResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameFriend;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameFriendRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerBlockRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.realtime.RealtimeHub;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Friends inside a world. A request becomes a friendship once the other player accepts it; only
 * friends see whether each other is online.
 */
@Service
@RequiredArgsConstructor
public class FriendService {

    public static final int LIMIT = 100;

    private final GameAccess access;
    private final GameFriendRepository friendRepository;
    private final GamePlayerRepository playerRepository;
    private final GamePlayerBlockRepository blockRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribeRepository tribeRepository;
    private final GameVillageRepository villageRepository;
    private final RealtimeHub realtime;

    @Transactional(readOnly = true)
    public FriendsResponse list(String authorizationHeader, UUID worldId) {
        return view(me(authorizationHeader, worldId));
    }

    @Transactional
    public FriendsResponse add(String authorizationHeader, UUID worldId, String playerName) {
        GamePlayer me = me(authorizationHeader, worldId);
        GamePlayer other = playerRepository.findByWorldIdAndNameIgnoreCase(worldId, playerName == null ? "" : playerName.strip())
                .orElseThrow(() -> GameException.notFound("PLAYER_NOT_FOUND", "Jogador não encontrado."));
        if (other.getId().equals(me.getId())) {
            throw GameException.badRequest("FRIEND_SELF", "Você não pode adicionar a si mesmo.");
        }
        if (blockRepository.existsByPlayerIdAndBlockedId(other.getId(), me.getId())
                || blockRepository.existsByPlayerIdAndBlockedId(me.getId(), other.getId())) {
            throw GameException.conflict("FRIEND_BLOCKED", "Não é possível adicionar este jogador.");
        }
        GameFriend pair = friendRepository.findPair(me.getId(), other.getId()).orElse(null);
        if (pair != null) {
            if (pair.isAccepted()) {
                throw GameException.conflict("FRIEND_EXISTS", other.getName() + " já é seu amigo.");
            }
            if (pair.getPlayerId().equals(me.getId())) {
                throw GameException.conflict("FRIEND_PENDING", "Você já pediu a amizade de " + other.getName() + ".");
            }
            // They asked first: adding them back accepts.
            accept(pair);
            return view(me);
        }
        if (friendRepository.findAllOf(me.getId()).size() >= LIMIT) {
            throw GameException.conflict("FRIEND_LIMIT", "Você chegou ao limite de " + LIMIT + " amigos e pedidos.");
        }
        friendRepository.save(GameFriend.builder()
                .worldId(worldId)
                .playerId(me.getId())
                .friendId(other.getId())
                .createdAt(access.now())
                .build());
        realtime.toPlayer(other.getId(), "friends", Map.of());
        return view(me);
    }

    @Transactional
    public FriendsResponse acceptRequest(String authorizationHeader, UUID requestId) {
        GameFriend request = require(requestId);
        GamePlayer me = me(authorizationHeader, request.getWorldId());
        if (!request.getFriendId().equals(me.getId()) || request.isAccepted()) {
            throw notFound();
        }
        accept(request);
        return view(me);
    }

    /** Declines a request, takes back your own, or ends a friendship. */
    @Transactional
    public FriendsResponse remove(String authorizationHeader, UUID requestId) {
        GameFriend request = require(requestId);
        GamePlayer me = me(authorizationHeader, request.getWorldId());
        if (!request.getPlayerId().equals(me.getId()) && !request.getFriendId().equals(me.getId())) {
            throw notFound();
        }
        friendRepository.delete(request);
        realtime.toPlayer(request.other(me.getId()), "friends", Map.of());
        return view(me);
    }

    /** For a player's profile: NONE, FRIEND, SENT or RECEIVED, with the request to act on. */
    @Transactional(readOnly = true)
    public FriendStatus status(GamePlayer viewer, UUID playerId) {
        return friendRepository.findPair(viewer.getId(), playerId)
                .map(f -> new FriendStatus(f.isAccepted() ? "FRIEND" : f.getPlayerId().equals(viewer.getId()) ? "SENT" : "RECEIVED", f.getId()))
                .orElse(new FriendStatus("NONE", null));
    }

    // --------------------------------------------------------------- helpers

    private void accept(GameFriend request) {
        request.setAccepted(true);
        request.setAcceptedAt(access.now());
        friendRepository.save(request);
        realtime.toPlayers(List.of(request.getPlayerId(), request.getFriendId()), "friends", Map.of());
    }

    private FriendsResponse view(GamePlayer me) {
        List<GameFriend> all = friendRepository.findAllOf(me.getId());
        Map<UUID, GamePlayer> players = new java.util.HashMap<>();
        playerRepository.findAllById(all.stream().map(f -> f.other(me.getId())).toList()).forEach(p -> players.put(p.getId(), p));
        List<Friend> friends = all.stream().filter(GameFriend::isAccepted)
                .map(f -> friend(f, players.get(f.other(me.getId())), true))
                .filter(java.util.Objects::nonNull)
                .sorted(Comparator.comparing(Friend::online).reversed().thenComparing(Friend::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        List<Friend> received = all.stream().filter(f -> !f.isAccepted() && f.getFriendId().equals(me.getId()))
                .map(f -> friend(f, players.get(f.getPlayerId()), false)).filter(java.util.Objects::nonNull).toList();
        List<Friend> sent = all.stream().filter(f -> !f.isAccepted() && f.getPlayerId().equals(me.getId()))
                .map(f -> friend(f, players.get(f.getFriendId()), false)).filter(java.util.Objects::nonNull).toList();
        int online = (int) friends.stream().filter(Friend::online).count();
        return new FriendsResponse(online, friends, received, sent);
    }

    private Friend friend(GameFriend link, GamePlayer player, boolean accepted) {
        if (player == null) {
            return null;
        }
        List<GameVillage> villages = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId());
        long points = villages.stream().mapToLong(v -> v.getPoints() == null ? 0 : v.getPoints()).sum();
        GameTribe tribe = memberRepository.findById(player.getId()).flatMap(m -> tribeRepository.findById(m.getTribeId())).orElse(null);
        boolean online = accepted && realtime.isOnline(player.getUserId());
        return new Friend(
                link.getId(),
                player.getId(),
                player.getName(),
                tribe == null ? null : tribe.getTag(),
                tribe == null ? null : tribe.getId(),
                points,
                villages.size(),
                online,
                accepted && !online ? realtime.lastSeen(player.getUserId()) : null,
                accepted ? link.getAcceptedAt() : link.getCreatedAt()
        );
    }

    private GameFriend require(UUID id) {
        return friendRepository.findById(id).orElseThrow(FriendService::notFound);
    }

    private static GameException notFound() {
        return GameException.notFound("FRIEND_NOT_FOUND", "Pedido de amizade não encontrado.");
    }

    private GamePlayer me(String authorizationHeader, UUID worldId) {
        return access.requirePlayer(access.requireUser(authorizationHeader), worldId);
    }
}
