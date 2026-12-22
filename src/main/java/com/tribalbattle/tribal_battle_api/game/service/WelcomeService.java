package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.WelcomeDtos.Todo;
import com.tribalbattle.tribal_battle_api.game.dto.WelcomeDtos.WelcomeResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameCommand;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameReport;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameCommandRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameReportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.CommandType;
import com.tribalbattle.tribal_battle_api.game.rules.DailyReward;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Records each visit to a world and, when the player was away for a day or more, sums up what
 * happened and what is worth doing now. The game shows that summary once, on arrival.
 */
@Service
@RequiredArgsConstructor
public class WelcomeService {

    /** Away at least this long before the summary shows. */
    public static final Duration AWAY = Duration.ofHours(24);
    static final double FULL = 0.9;
    static final Set<String> LOST = Set.of("DEFENSE_LOST", "VILLAGE_LOST");
    static final Set<String> WON = Set.of("DEFENSE_WON");
    static final Set<String> ATTACKS = Set.of("ATTACK_WON", "ATTACK_LOST", "CONQUEST");

    private final GameAccess access;
    private final ProgressService progress;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;
    private final GameReportRepository reportRepository;
    private final GameCommandRepository commandRepository;
    private final TransactionTemplate transaction;

    public WelcomeResponse visit(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        int questsReady = progress.summary(authorizationHeader, worldId).questsReady();
        return transaction.execute(status -> {
            GameWorld world = access.requireWorld(worldId);
            GamePlayer player = access.requirePlayer(user, worldId);
            Instant now = access.now();
            Instant last = player.getLastVisitAt();
            // A sitter looking after the account does not count as the owner coming back.
            if (access.currentSitting().isEmpty()) {
                player.setLastVisitAt(now);
                playerRepository.save(player);
            }
            boolean show = last != null && !last.plus(AWAY).isAfter(now);
            if (!show) {
                return new WelcomeResponse(false, last, 0, 0, 0, 0, List.of());
            }
            List<GameReport> since = reportRepository.findAllByPlayerIdOrderByEventAtDescIdDesc(player.getId(), PageRequest.of(0, 300))
                    .stream().filter(r -> r.getEventAt().isAfter(last)).toList();
            long won = since.stream().filter(r -> WON.contains(r.getKind())).count();
            long lost = since.stream().filter(r -> LOST.contains(r.getKind())).count();
            long attacks = since.stream().filter(r -> ATTACKS.contains(r.getKind())).count();

            List<GameVillage> villages = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId());
            List<Todo> todos = new ArrayList<>();
            List<UUID> ids = villages.stream().map(GameVillage::getId).toList();
            List<GameCommand> incoming = ids.isEmpty() ? List.of()
                    : commandRepository.findByTargetVillageIdInAndTypeOrderByArrivesAtAsc(ids, CommandType.ATTACK, PageRequest.of(0, 200))
                            .stream().filter(c -> c.getArrivesAt().isAfter(now)).toList();
            if (!incoming.isEmpty()) {
                GameVillage first = villages.stream().filter(v -> v.getId().equals(incoming.get(0).getTargetVillageId())).findFirst().orElse(null);
                todos.add(new Todo("ATTACKS", incoming.size(), first == null ? null : first.getId(), first == null ? null : first.getName()));
            }
            if (lost > 0) {
                todos.add(new Todo("LOST", lost, null, null));
            }
            long unread = reportRepository.countByPlayerIdAndReadAtIsNull(player.getId());
            if (unread > 0) {
                todos.add(new Todo("REPORTS", unread, null, null));
            }
            if (DailyReward.available(player.getDailyClaimedOn(), now)) {
                todos.add(new Todo("DAILY", 1, null, null));
            }
            if (questsReady > 0) {
                todos.add(new Todo("QUESTS", questsReady, null, null));
            }
            for (GameVillage village : villages) {
                VillageEngine.synchronize(village, world.getSpeed(), now);
                long cap = VillageEngine.storageCapacity(village);
                if (Math.max(village.getWood(), Math.max(village.getStone(), village.getIron())) >= cap * FULL) {
                    todos.add(new Todo("FULL", 1, village.getId(), village.getName()));
                }
                if (village.getBuildOrders().isEmpty()) {
                    todos.add(new Todo("IDLE", 1, village.getId(), village.getName()));
                }
            }
            villageRepository.saveAll(villages);
            long hours = Duration.between(last, now).toHours();
            return new WelcomeResponse(true, last, hours, won, lost, attacks, todos.size() > 12 ? todos.subList(0, 12) : todos);
        });
    }
}
