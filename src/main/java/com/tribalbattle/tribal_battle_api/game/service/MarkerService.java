package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.MarkerDtos.FavoriteRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MarkerDtos.FavoriteResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MarkerDtos.MarkRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MarkerDtos.MarkResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MarkerDtos.MarkersResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameMapFavorite;
import com.tribalbattle.tribal_battle_api.game.entity.GameMapMark;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameMapFavoriteRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameMapMarkRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Map marks (a colour per player or tribe, optionally shared with your tribe) and favourite villages. */
@Service
@RequiredArgsConstructor
public class MarkerService {

    /** The colours a mark can have: clear on the map and different from the relation colours. */
    public static final List<String> COLORS = List.of(
            "#e8483b", "#f08a24", "#f2d03b", "#5fbf3a", "#1fb59b", "#3d8fe0", "#7b4fd6", "#e35fb0", "#f5f0e6", "#2b2b2b");
    public static final int MAX_MARKS = 100;
    public static final int MAX_FAVORITES = 50;

    private final GameAccess access;
    private final GameMapMarkRepository markRepository;
    private final GameMapFavoriteRepository favoriteRepository;
    private final GamePlayerRepository playerRepository;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameVillageRepository villageRepository;

    @Transactional(readOnly = true)
    public MarkersResponse state(String authorizationHeader, UUID worldId) {
        return response(player(authorizationHeader, worldId));
    }

    @Transactional
    public MarkersResponse mark(String authorizationHeader, UUID worldId, MarkRequest request) {
        GamePlayer player = player(authorizationHeader, worldId);
        GameMapMark.Target type = targetType(request.targetType());
        if (!COLORS.contains(request.color().toLowerCase())) {
            throw GameException.badRequest("MARK_BAD_COLOR", "Escolha uma das cores da paleta.");
        }
        requireTarget(player, type, request.targetId());
        GameMapMark mark = markRepository.findByPlayerIdAndTargetTypeAndTargetId(player.getId(), type, request.targetId())
                .orElseGet(() -> {
                    if (markRepository.countByPlayerId(player.getId()) >= MAX_MARKS) {
                        throw GameException.conflict("MARK_LIMIT", "Você já tem " + MAX_MARKS + " marcadores. Apague algum antes.");
                    }
                    return GameMapMark.builder().playerId(player.getId()).targetType(type).targetId(request.targetId()).build();
                });
        mark.setColor(request.color().toLowerCase());
        mark.setShared(request.shared());
        mark.setUpdatedAt(access.now());
        markRepository.save(mark);
        return response(player);
    }

    @Transactional
    public MarkersResponse unmark(String authorizationHeader, UUID worldId, String targetType, UUID targetId) {
        GamePlayer player = player(authorizationHeader, worldId);
        markRepository.findByPlayerIdAndTargetTypeAndTargetId(player.getId(), targetType(targetType), targetId)
                .ifPresent(markRepository::delete);
        return response(player);
    }

    @Transactional
    public MarkersResponse favorite(String authorizationHeader, UUID worldId, UUID villageId, FavoriteRequest request) {
        GamePlayer player = player(authorizationHeader, worldId);
        GameVillage village = villageRepository.findById(villageId)
                .filter(v -> v.getWorldId().equals(worldId))
                .orElseThrow(GameAccess::villageNotFound);
        String note = request == null || request.note() == null || request.note().isBlank() ? null : request.note().trim();
        GameMapFavorite favorite = favoriteRepository.findByPlayerIdAndVillageId(player.getId(), village.getId())
                .orElseGet(() -> {
                    if (favoriteRepository.countByPlayerId(player.getId()) >= MAX_FAVORITES) {
                        throw GameException.conflict("FAVORITE_LIMIT", "Você já tem " + MAX_FAVORITES + " favoritos. Apague algum antes.");
                    }
                    return GameMapFavorite.builder().playerId(player.getId()).villageId(village.getId()).createdAt(access.now()).build();
                });
        favorite.setNote(note);
        favoriteRepository.save(favorite);
        return response(player);
    }

    @Transactional
    public MarkersResponse unfavorite(String authorizationHeader, UUID worldId, UUID villageId) {
        GamePlayer player = player(authorizationHeader, worldId);
        favoriteRepository.findByPlayerIdAndVillageId(player.getId(), villageId).ifPresent(favoriteRepository::delete);
        return response(player);
    }

    private GamePlayer player(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        return access.requirePlayer(user, worldId);
    }

    private static GameMapMark.Target targetType(String value) {
        try {
            return GameMapMark.Target.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw GameException.badRequest("MARK_BAD_TARGET", "Marque um jogador ou uma tribo.");
        }
    }

    private void requireTarget(GamePlayer player, GameMapMark.Target type, UUID targetId) {
        boolean exists = switch (type) {
            case PLAYER -> playerRepository.findById(targetId).filter(p -> p.getWorldId().equals(player.getWorldId())).isPresent();
            case TRIBE -> tribeRepository.findById(targetId).filter(t -> t.getWorldId().equals(player.getWorldId())).isPresent();
        };
        if (!exists) {
            throw GameException.notFound("MARK_TARGET_NOT_FOUND", type == GameMapMark.Target.PLAYER ? "Jogador não encontrado." : "Tribo não encontrada.");
        }
        if (type == GameMapMark.Target.PLAYER && targetId.equals(player.getId())) {
            throw GameException.badRequest("MARK_SELF", "Suas aldeias já têm cor própria no mapa.");
        }
    }

    private MarkersResponse response(GamePlayer player) {
        List<GameMapMark> own = markRepository.findAllByPlayerId(player.getId());
        List<GameMapMark> shared = List.of();
        UUID tribeId = memberRepository.findById(player.getId()).map(GameTribeMember::getTribeId).orElse(null);
        if (tribeId != null) {
            Set<UUID> mates = memberRepository.findAllByTribeId(tribeId).stream()
                    .map(GameTribeMember::getPlayerId)
                    .filter(id -> !id.equals(player.getId()))
                    .collect(Collectors.toSet());
            if (!mates.isEmpty()) {
                shared = markRepository.findAllByPlayerIdInAndSharedTrue(mates).stream()
                        .sorted(Comparator.comparing(GameMapMark::getUpdatedAt).reversed())
                        .toList();
            }
        }

        Set<UUID> playerIds = new HashSet<>();
        Set<UUID> tribeIds = new HashSet<>();
        for (List<GameMapMark> list : List.of(own, shared)) {
            for (GameMapMark mark : list) {
                (mark.getTargetType() == GameMapMark.Target.PLAYER ? playerIds : tribeIds).add(mark.getTargetId());
                playerIds.add(mark.getPlayerId());
            }
        }
        List<GameMapFavorite> favorites = favoriteRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId());
        Map<UUID, GameVillage> villages = villageRepository.findAllById(favorites.stream().map(GameMapFavorite::getVillageId).toList())
                .stream().collect(Collectors.toMap(GameVillage::getId, Function.identity()));
        villages.values().forEach(v -> {
            if (v.getPlayerId() != null) playerIds.add(v.getPlayerId());
        });
        Map<UUID, GamePlayer> players = playerRepository.findAllById(playerIds).stream()
                .collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
        Map<UUID, GameTribe> tribes = tribeRepository.findAllById(tribeIds).stream()
                .collect(Collectors.toMap(GameTribe::getId, Function.identity()));

        List<MarkResponse> marks = new ArrayList<>();
        Map<String, Boolean> seen = new HashMap<>();
        for (GameMapMark mark : own) {
            seen.put(mark.getTargetType() + ":" + mark.getTargetId(), true);
            toResponse(mark, true, players, tribes, marks);
        }
        for (GameMapMark mark : shared) {
            if (seen.putIfAbsent(mark.getTargetType() + ":" + mark.getTargetId(), true) == null) {
                toResponse(mark, false, players, tribes, marks);
            }
        }
        marks.sort(Comparator.comparing(MarkResponse::mine).reversed().thenComparing(MarkResponse::targetName, String.CASE_INSENSITIVE_ORDER));

        List<FavoriteResponse> favoriteList = favorites.stream()
                .filter(f -> villages.containsKey(f.getVillageId()))
                .map(f -> {
                    GameVillage v = villages.get(f.getVillageId());
                    GamePlayer owner = v.getPlayerId() == null ? null : players.get(v.getPlayerId());
                    return new FavoriteResponse(v.getId(), v.getName(), v.getX(), v.getY(),
                            v.getPlayerId(), owner == null ? null : owner.getName(), f.getNote());
                })
                .toList();
        return new MarkersResponse(COLORS, MAX_MARKS, MAX_FAVORITES, marks, favoriteList);
    }

    private static void toResponse(GameMapMark mark, boolean mine, Map<UUID, GamePlayer> players, Map<UUID, GameTribe> tribes, List<MarkResponse> out) {
        String name;
        if (mark.getTargetType() == GameMapMark.Target.PLAYER) {
            GamePlayer target = players.get(mark.getTargetId());
            if (target == null) return;
            name = target.getName();
        } else {
            GameTribe target = tribes.get(mark.getTargetId());
            if (target == null) return;
            name = "[" + target.getTag() + "] " + target.getName();
        }
        GamePlayer author = players.get(mark.getPlayerId());
        out.add(new MarkResponse(mark.getTargetType().name(), mark.getTargetId(), name, mark.getColor(), mark.isShared(), mine,
                author == null ? null : author.getName()));
    }
}
