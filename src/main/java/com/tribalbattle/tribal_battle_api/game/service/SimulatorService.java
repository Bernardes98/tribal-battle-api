package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.SimulatorDtos.SimulateRequest;
import com.tribalbattle.tribal_battle_api.game.dto.SimulatorDtos.SimulationPrefill;
import com.tribalbattle.tribal_battle_api.game.dto.SimulatorDtos.SimulationResponse;
import com.tribalbattle.tribal_battle_api.game.dto.SimulatorDtos.SimulationResult;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameReport;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameReportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BattleSimulator;
import com.tribalbattle.tribal_battle_api.game.rules.HeroItem;
import com.tribalbattle.tribal_battle_api.game.rules.NightAndMorale;
import com.tribalbattle.tribal_battle_api.game.rules.Technology;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The battle simulator: the real combat rules on troops the player types in. */
@Service
@RequiredArgsConstructor
public class SimulatorService {

    /** Reports about a village the attacker saw from their own side. */
    private static final Set<String> ATTACKER_REPORTS = Set.of("SCOUT", "ATTACK_WON", "ATTACK_LOST");
    private static final int REPORTS_SEARCHED = 200;

    private final GameAccess access;
    private final GameVillageRepository villageRepository;
    private final GamePlayerRepository playerRepository;
    private final GameReportRepository reportRepository;
    private final ObjectMapper objectMapper;

    public SimulationResponse simulate(String authorizationHeader, SimulateRequest request) {
        access.requireUser(authorizationHeader);
        BattleSimulator.Setup setup = new BattleSimulator.Setup(
                units(request.attackers(), "atacantes"),
                units(request.defenders(), "defensores"),
                request.wall(),
                request.attackResearch(),
                request.defenseResearch(),
                request.morale() / 100.0,
                request.night(),
                item(request.attackerItem()),
                item(request.defenderItem()),
                request.attackTribe() == null ? 0 : request.attackTribe(),
                request.defenseTribe() == null ? 0 : request.defenseTribe());
        if (setup.attackers().isEmpty()) {
            throw GameException.badRequest("SIM_NO_ATTACKERS", "Coloque ao menos uma tropa no ataque.");
        }
        return new SimulationResponse(BattleSimulator.run(setup).stream().map(SimulatorService::toResponse).toList());
    }

    /** Your troops at home in this village, and what your latest report says about the target. */
    @Transactional(readOnly = true)
    public SimulationPrefill prefill(String authorizationHeader, UUID villageId, UUID targetId) {
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, villageId);
        GameVillage origin = context.village();
        GamePlayer player = context.player();
        GameVillage target = villageRepository.findById(targetId)
                .filter(v -> v.getWorldId().equals(origin.getWorldId()))
                .orElseThrow(GameAccess::villageNotFound);
        boolean barbarian = target.getPlayerId() == null;

        Map<String, Integer> attackers = new LinkedHashMap<>();
        origin.getUnits().forEach((unit, amount) -> {
            if (amount > 0 && unit != UnitType.EMISSARY) {
                attackers.put(unit.name(), amount);
            }
        });
        double morale = com.tribalbattle.tribal_battle_api.game.rules.WorldRules.morale(context.world(), villageRepository.totalPoints(player.getId()),
                barbarian ? 0 : villageRepository.totalPoints(target.getPlayerId()), barbarian);

        Map<String, Integer> defenders = new LinkedHashMap<>();
        Integer wall = null;
        java.time.Instant intelAt = null;
        for (GameReport report : reportRepository.findAllByPlayerIdOrderByEventAtDescIdDesc(player.getId(), PageRequest.of(0, REPORTS_SEARCHED))) {
            if (!ATTACKER_REPORTS.contains(report.getKind())) {
                continue;
            }
            JsonNode body = objectMapper.readTree(report.getPayload());
            if (!targetId.toString().equals(body.path("defender").path("id").asText(null))) {
                continue;
            }
            JsonNode troops = body.path("defenderTroops");
            if (troops.isNull() || troops.isMissingNode()) {
                continue;
            }
            troops.path("units").properties().forEach(entry -> {
                int left = entry.getValue().asInt() - troops.path("lost").path(entry.getKey()).asInt(0);
                if (left > 0) {
                    defenders.put(entry.getKey(), left);
                }
            });
            wall = body.path("wallAfter").asInt();
            intelAt = report.getEventAt();
            break;
        }

        return new SimulationPrefill(
                attackers,
                origin.researchLevel(Technology.ARMS),
                origin.getTribeAttack(),
                origin.unitCount(UnitType.HERO) > 0 && player.getHeroItem() != null ? player.getHeroItem().name() : null,
                (int) Math.round(morale * 100),
                com.tribalbattle.tribal_battle_api.game.rules.WorldRules.nightFactor(context.world(), context.now(), barbarian) > 1,
                target.getName(),
                target.getX(),
                target.getY(),
                barbarian,
                defenders,
                wall,
                target.getTribeDefense(),
                intelAt);
    }

    private static Map<UnitType, Integer> units(Map<String, Integer> input, String side) {
        Map<UnitType, Integer> units = new EnumMap<>(UnitType.class);
        input.forEach((name, amount) -> {
            UnitType unit;
            try {
                unit = UnitType.valueOf(name);
            } catch (IllegalArgumentException e) {
                throw GameException.badRequest("SIM_BAD_UNIT", "Tropa desconhecida: " + name + ".");
            }
            if (amount == null || amount < 0 || amount > 1_000_000) {
                throw GameException.badRequest("SIM_BAD_AMOUNT", "Quantidade inválida de " + unit.label() + " nos " + side + ".");
            }
            if (amount > 0) {
                units.put(unit, unit == UnitType.HERO ? 1 : amount);
            }
        });
        return units;
    }

    private static HeroItem item(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return HeroItem.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw GameException.badRequest("SIM_BAD_ITEM", "Item desconhecido: " + name + ".");
        }
    }

    private static SimulationResult toResponse(BattleSimulator.Result r) {
        return new SimulationResult(r.label(), r.luck(), r.battle(), r.attackerWon(),
                Math.round(r.attackPower()), Math.round(r.defensePower()),
                names(r.attackerLost()), names(r.defenderLost()), names(r.attackerSurvivors()), names(r.defenderSurvivors()),
                r.wallDuring(), r.wallAfter(), r.carry(), r.scoutsLost(),
                population(r.attackerLost()), population(r.defenderLost()));
    }

    private static Map<String, Integer> names(Map<UnitType, Integer> units) {
        Map<String, Integer> result = new LinkedHashMap<>();
        units.forEach((unit, amount) -> {
            if (amount > 0) {
                result.put(unit.name(), amount);
            }
        });
        return result;
    }

    private static int population(Map<UnitType, Integer> units) {
        return units.entrySet().stream().mapToInt(e -> e.getKey().population() * e.getValue()).sum();
    }
}
