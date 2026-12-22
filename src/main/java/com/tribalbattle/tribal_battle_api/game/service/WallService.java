package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.ProfileDtos.CrestDto;
import com.tribalbattle.tribal_battle_api.game.dto.WallDtos.WallPost;
import com.tribalbattle.tribal_battle_api.game.dto.WallDtos.WallPostRequest;
import com.tribalbattle.tribal_battle_api.game.dto.WallDtos.WallResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameWallPost;
import com.tribalbattle.tribal_battle_api.realtime.RealtimeHub;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerBlockRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWallPostRepository;
import com.tribalbattle.tribal_battle_api.game.rules.Crest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Messages players leave on each other's profiles. The owner can close the wall, which also hides
 * what was written; the owner and the author can delete a message. Players the owner blocked cannot
 * write, and each author can post once every 30 seconds on the same wall.
 */
@Service
@RequiredArgsConstructor
public class WallService {

    public static final int MAX_LENGTH = 300;
    static final Duration COOLDOWN = Duration.ofSeconds(30);

    private final GameAccess access;
    private final WordFilter wordFilter;
    private final GamePlayerRepository playerRepository;
    private final GamePlayerBlockRepository blockRepository;
    private final GameWallPostRepository wallRepository;
    private final RealtimeHub realtime;

    @Transactional(readOnly = true)
    public WallResponse wall(String authorizationHeader, UUID ownerId) {
        GamePlayer owner = requireOwner(ownerId);
        GamePlayer viewer = access.requirePlayer(access.requireUser(authorizationHeader), owner.getWorldId());
        return response(owner, viewer);
    }

    @Transactional
    public WallResponse post(String authorizationHeader, UUID ownerId, WallPostRequest request) {
        GamePlayer owner = requireOwner(ownerId);
        GamePlayer author = access.requirePlayer(access.requireUser(authorizationHeader), owner.getWorldId());
        access.requireNotSitting();
        if (!owner.wallIsOpen()) {
            throw GameException.conflict("WALL_CLOSED", owner.getName() + " fechou o mural.");
        }
        if (blockRepository.existsByPlayerIdAndBlockedId(owner.getId(), author.getId())) {
            throw GameException.conflict("WALL_BLOCKED", "Você não pode escrever no mural de " + owner.getName() + ".");
        }
        String text = request == null || request.text() == null ? "" : request.text().replaceAll("\\p{Cntrl}", " ").trim();
        if (text.isEmpty()) {
            throw GameException.badRequest("WALL_EMPTY", "Escreva uma mensagem.");
        }
        if (text.length() > MAX_LENGTH) {
            throw GameException.badRequest("WALL_TOO_LONG", "A mensagem tem no máximo " + MAX_LENGTH + " caracteres.");
        }
        if (wallRepository.existsByOwnerIdAndAuthorIdAndCreatedAtAfter(owner.getId(), author.getId(), access.now().minus(COOLDOWN))) {
            throw GameException.conflict("WALL_TOO_FAST", "Espere um pouco antes de escrever de novo neste mural.");
        }
        wallRepository.save(GameWallPost.builder()
                .worldId(owner.getWorldId())
                .ownerId(owner.getId())
                .authorId(author.getId())
                .text(wordFilter.clean(text))
                .createdAt(access.now())
                .build());
        if (!owner.getId().equals(author.getId())) {
            realtime.toPlayer(owner.getId(), "wall", Map.of("from", author.getName()));
        }
        return response(owner, author);
    }

    @Transactional
    public WallResponse delete(String authorizationHeader, UUID ownerId, UUID postId) {
        GamePlayer owner = requireOwner(ownerId);
        GamePlayer viewer = access.requirePlayer(access.requireUser(authorizationHeader), owner.getWorldId());
        GameWallPost post = wallRepository.findById(postId)
                .filter(p -> p.getOwnerId().equals(owner.getId()))
                .orElseThrow(() -> GameException.notFound("WALL_POST_NOT_FOUND", "Mensagem não encontrada."));
        if (!viewer.getId().equals(owner.getId()) && !viewer.getId().equals(post.getAuthorId())) {
            throw GameException.conflict("WALL_NOT_YOURS", "Só o dono do mural ou quem escreveu pode apagar.");
        }
        wallRepository.delete(post);
        return response(owner, viewer);
    }

    private GamePlayer requireOwner(UUID ownerId) {
        return playerRepository.findById(ownerId)
                .orElseThrow(() -> GameException.notFound("PLAYER_NOT_FOUND", "Jogador não encontrado."));
    }

    private WallResponse response(GamePlayer owner, GamePlayer viewer) {
        boolean mine = owner.getId().equals(viewer.getId());
        if (!owner.wallIsOpen()) {
            return new WallResponse(false, false, MAX_LENGTH, List.of());
        }
        boolean canWrite = !blockRepository.existsByPlayerIdAndBlockedId(owner.getId(), viewer.getId());
        List<GameWallPost> posts = wallRepository.findTop50ByOwnerIdOrderByCreatedAtDesc(owner.getId());
        Map<UUID, GamePlayer> authors = playerRepository.findAllById(posts.stream().map(GameWallPost::getAuthorId).distinct().toList())
                .stream().collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
        List<WallPost> out = posts.stream().map(p -> {
            GamePlayer a = authors.get(p.getAuthorId());
            return new WallPost(p.getId(), p.getAuthorId(), a == null ? "?" : a.getName(),
                    a == null ? null : CrestDto.of(Crest.parse(a.getCrest(), a.getId())), p.getText(), p.getCreatedAt(),
                    mine || viewer.getId().equals(p.getAuthorId()));
        }).toList();
        return new WallResponse(true, canWrite, MAX_LENGTH, out);
    }
}
