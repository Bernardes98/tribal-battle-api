package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.SitterDtos.SitLogEntry;
import com.tribalbattle.tribal_battle_api.game.dto.SitterDtos.SitterInfo;
import com.tribalbattle.tribal_battle_api.game.dto.SitterDtos.SitterOverview;
import com.tribalbattle.tribal_battle_api.game.dto.SitterDtos.SittingInfo;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameSitLog;
import com.tribalbattle.tribal_battle_api.game.entity.GameSitter;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameSitLogRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameSitterRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Account sitting: a player names one trusted player of the same world who may play the
 * account while they are away. The sitter plays it through the same screens; account-level
 * decisions stay with the owner, and the owner sees what the sitter did.
 */
@Service
@RequiredArgsConstructor
public class SitterService {

    /** How many accounts one player may sit at the same time. */
    public static final int MAX_ACCOUNTS = 2;

    private final GameAccess access;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;
    private final GameSitterRepository sitterRepository;
    private final GameSitLogRepository logRepository;

    @Transactional(readOnly = true)
    public SitterOverview overview(String authorizationHeader, UUID worldId) {
        GamePlayer me = own(authorizationHeader, worldId);
        return overviewOf(me);
    }

    @Transactional
    public SitterOverview name(String authorizationHeader, UUID worldId, String name) {
        GamePlayer me = own(authorizationHeader, worldId);
        GameAccess.requireOpen(access.requireWorld(worldId));
        if (name == null || name.isBlank()) {
            throw GameException.badRequest("SITTER_NAME", "Escreva o nome do jogador.");
        }
        GamePlayer sitter = playerRepository.findByWorldIdAndNameIgnoreCase(worldId, name.trim())
                .orElseThrow(() -> GameException.notFound("PLAYER_NOT_FOUND", "Jogador não encontrado neste mundo."));
        if (sitter.getId().equals(me.getId())) {
            throw GameException.badRequest("SITTER_SELF", "Você não pode ser o seu próprio substituto.");
        }
        if (sitterRepository.findFirstByOwnerPlayerIdAndEndedAtIsNull(me.getId()).isPresent()) {
            throw GameException.conflict("SITTER_EXISTS", "Você já tem um substituto. Remova-o antes de escolher outro.");
        }
        if (sitterRepository.countBySitterPlayerIdAndEndedAtIsNull(sitter.getId()) >= MAX_ACCOUNTS) {
            throw GameException.conflict("SITTER_LIMIT",
                    sitter.getName() + " já substitui " + MAX_ACCOUNTS + " contas, o máximo permitido.");
        }
        sitterRepository.save(GameSitter.builder()
                .worldId(worldId)
                .ownerPlayerId(me.getId())
                .sitterPlayerId(sitter.getId())
                .createdAt(access.now())
                .build());
        return overviewOf(me);
    }

    /** The owner takes the account back. */
    @Transactional
    public SitterOverview remove(String authorizationHeader, UUID worldId) {
        GamePlayer me = own(authorizationHeader, worldId);
        GameSitter sitting = sitterRepository.findFirstByOwnerPlayerIdAndEndedAtIsNull(me.getId())
                .orElseThrow(() -> GameException.notFound("SITTER_NONE", "Você não tem substituto."));
        sitting.setEndedAt(access.now());
        return overviewOf(me);
    }

    /** The sitter gives an account back. */
    @Transactional
    public SitterOverview leave(String authorizationHeader, UUID worldId, UUID ownerPlayerId) {
        GamePlayer me = own(authorizationHeader, worldId);
        GameSitter sitting = sitterRepository.findFirstByOwnerPlayerIdAndSitterPlayerIdAndEndedAtIsNull(ownerPlayerId, me.getId())
                .orElseThrow(() -> GameException.notFound("SITTING_NONE", "Você não substitui esta conta."));
        sitting.setEndedAt(access.now());
        return overviewOf(me);
    }

    /** Records one change a sitter made; called once the request succeeded. */
    @Transactional
    public void log(GameSitter sitting, String action) {
        logRepository.save(GameSitLog.builder()
                .sitterId(sitting.getId())
                .ownerPlayerId(sitting.getOwnerPlayerId())
                .action(action.length() > 120 ? action.substring(0, 120) : action)
                .createdAt(access.now())
                .build());
    }

    // ------------------------------------------------------------- helpers

    private GamePlayer own(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        access.requireWorld(worldId);
        return access.requireOwnPlayer(user, worldId);
    }

    private SitterOverview overviewOf(GamePlayer me) {
        SitterInfo sitter = sitterRepository.findFirstByOwnerPlayerIdAndEndedAtIsNull(me.getId())
                .map(s -> new SitterInfo(s.getSitterPlayerId(), nameOf(s.getSitterPlayerId()), s.getCreatedAt()))
                .orElse(null);
        List<SittingInfo> sitting = sitterRepository.findAllBySitterPlayerIdAndEndedAtIsNullOrderByCreatedAtAsc(me.getId()).stream()
                .map(s -> new SittingInfo(s.getOwnerPlayerId(), nameOf(s.getOwnerPlayerId()), s.getCreatedAt(),
                        villageRepository.countByPlayerId(s.getOwnerPlayerId())))
                .toList();
        Map<UUID, String> sitterNames = new HashMap<>();
        List<SitLogEntry> log = logRepository.findTop50ByOwnerPlayerIdOrderByCreatedAtDesc(me.getId()).stream()
                .map(entry -> new SitLogEntry(
                        sitterNames.computeIfAbsent(entry.getSitterId(), id -> sitterRepository.findById(id)
                                .map(s -> nameOf(s.getSitterPlayerId())).orElse("?")),
                        entry.getAction(),
                        entry.getCreatedAt()))
                .toList();
        return new SitterOverview(sitter, sitting, log, MAX_ACCOUNTS);
    }

    private String nameOf(UUID playerId) {
        return playerRepository.findById(playerId).map(GamePlayer::getName).orElse("?");
    }
}
