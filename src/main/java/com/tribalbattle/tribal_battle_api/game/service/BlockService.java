package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.BlockListResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MessageDtos.BlockedPlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerBlock;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerBlockRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Players you no longer want messages from. */
@Service
@RequiredArgsConstructor
public class BlockService {

    public static final int LIMIT = 100;

    private final GameAccess access;
    private final GamePlayerRepository playerRepository;
    private final GamePlayerBlockRepository blockRepository;

    @Transactional(readOnly = true)
    public BlockListResponse list(String authorizationHeader, UUID worldId) {
        return listOf(me(authorizationHeader, worldId));
    }

    @Transactional
    public BlockListResponse block(String authorizationHeader, UUID worldId, String name) {
        GamePlayer me = me(authorizationHeader, worldId);
        GamePlayer other = playerRepository.findByWorldIdAndNameIgnoreCase(worldId, name == null ? "" : name.trim())
                .orElseThrow(() -> GameException.notFound("PLAYER_NOT_FOUND", "Jogador não encontrado."));
        if (other.getId().equals(me.getId())) {
            throw GameException.badRequest("BLOCK_SELF", "Você não pode bloquear a si mesmo.");
        }
        if (!blockRepository.existsByPlayerIdAndBlockedId(me.getId(), other.getId())) {
            if (blockRepository.countByPlayerId(me.getId()) >= LIMIT) {
                throw GameException.conflict("BLOCK_LIMIT", "Você pode bloquear no máximo " + LIMIT + " jogadores.");
            }
            blockRepository.save(GamePlayerBlock.builder()
                    .playerId(me.getId())
                    .blockedId(other.getId())
                    .createdAt(access.now())
                    .build());
        }
        return listOf(me);
    }

    @Transactional
    public BlockListResponse unblock(String authorizationHeader, UUID worldId, UUID playerId) {
        GamePlayer me = me(authorizationHeader, worldId);
        blockRepository.findByPlayerIdAndBlockedId(me.getId(), playerId).ifPresent(blockRepository::delete);
        blockRepository.flush();
        return listOf(me);
    }

    private BlockListResponse listOf(GamePlayer me) {
        List<GamePlayerBlock> blocks = blockRepository.findAllByPlayerIdOrderByCreatedAtDesc(me.getId());
        Map<UUID, GamePlayer> players = playerRepository.findAllById(blocks.stream().map(GamePlayerBlock::getBlockedId).toList())
                .stream().collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
        return new BlockListResponse(LIMIT, blocks.stream()
                .filter(b -> players.containsKey(b.getBlockedId()))
                .map(b -> new BlockedPlayer(b.getBlockedId(), players.get(b.getBlockedId()).getName(), b.getCreatedAt()))
                .toList());
    }

    private GamePlayer me(String authorizationHeader, UUID worldId) {
        return access.requirePlayer(access.requireUser(authorizationHeader), worldId);
    }
}
