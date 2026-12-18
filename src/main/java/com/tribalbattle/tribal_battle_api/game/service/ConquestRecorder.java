package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.ReportPayloads.VillageRef;
import com.tribalbattle.tribal_battle_api.game.entity.GameConquest;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.repository.GameConquestRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Writes down every conquest as it happens, for the world feed and the players' histories. */
@Component
@RequiredArgsConstructor
public class ConquestRecorder {

    private final GameConquestRepository conquestRepository;
    private final GamePlayerRepository playerRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribeRepository tribeRepository;
    private final TribeHistory history;

    /**
     * @param before the village as it was before changing hands
     * @param points the village's points when it was taken
     */
    public void record(UUID worldId, VillageRef before, int points, UUID newOwnerId, Instant at) {
        Optional<GameTribe> newTribe = tribeOf(newOwnerId);
        Optional<GameTribe> oldTribe = before.playerId() == null ? Optional.empty() : tribeOf(before.playerId());
        String winnerName = playerRepository.findById(newOwnerId).map(p -> p.getName()).orElse("?");
        conquestRepository.save(GameConquest.builder()
                .worldId(worldId)
                .villageId(before.id())
                .villageName(before.name())
                .x(before.x())
                .y(before.y())
                .points(points)
                .newOwnerId(newOwnerId)
                .newOwnerName(winnerName)
                .newTribeId(newTribe.map(GameTribe::getId).orElse(null))
                .newTribeTag(newTribe.map(GameTribe::getTag).orElse(null))
                .oldOwnerId(before.playerId())
                .oldOwnerName(before.playerName())
                .oldTribeId(oldTribe.map(GameTribe::getId).orElse(null))
                .oldTribeTag(oldTribe.map(GameTribe::getTag).orElse(null))
                .conqueredAt(at)
                .build());
        String place = before.name() + " (" + before.x() + "|" + before.y() + ")";
        UUID newTribeId = newTribe.map(GameTribe::getId).orElse(null);
        UUID oldTribeId = oldTribe.map(GameTribe::getId).orElse(null);
        String loser = before.playerName() == null ? "aldeia bárbara" : before.playerName();
        if (newTribeId != null) {
            String text = newTribeId.equals(oldTribeId)
                    ? winnerName + " tomou " + place + " de " + loser + ", da própria tribo."
                    : winnerName + " conquistou " + place + " de " + loser
                            + oldTribe.map(t -> " [" + t.getTag() + "]").orElse("") + ".";
            history.record(newTribeId, TribeHistory.Kind.CONQUERED, text, newOwnerId, before.x(), before.y(), at);
        }
        if (oldTribeId != null && !oldTribeId.equals(newTribeId)) {
            history.record(oldTribeId, TribeHistory.Kind.LOST, loser + " perdeu " + place + " para " + winnerName
                    + newTribe.map(t -> " [" + t.getTag() + "]").orElse("") + ".", before.playerId(), before.x(), before.y(), at);
        }
    }

    private Optional<GameTribe> tribeOf(UUID playerId) {
        return memberRepository.findById(playerId).flatMap(member -> tribeRepository.findById(member.getTribeId()));
    }
}
