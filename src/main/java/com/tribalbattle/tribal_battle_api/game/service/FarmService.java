package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.FarmDtos.FarmResponse;
import com.tribalbattle.tribal_battle_api.game.dto.FarmDtos.FarmSendRequest;
import com.tribalbattle.tribal_battle_api.game.dto.FarmDtos.FarmTargetResponse;
import com.tribalbattle.tribal_battle_api.game.dto.FarmDtos.FarmTemplateResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.CommandResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.SendCommandRequest;
import com.tribalbattle.tribal_battle_api.game.entity.FarmResult;
import com.tribalbattle.tribal_battle_api.game.entity.FarmTemplate;
import com.tribalbattle.tribal_battle_api.game.entity.GameCommand;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.FarmResultRepository;
import com.tribalbattle.tribal_battle_api.game.repository.FarmTemplateRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameCommandRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.CombatResolver;
import com.tribalbattle.tribal_battle_api.game.rules.CommandType;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.game.service.GameAccess.VillageContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Farm assistant: the player saves two troop groups (A and B) and raids the barbarian
 * villages around with one click, seeing how the last attack on each one went.
 */
@Service
@RequiredArgsConstructor
public class FarmService {

    public static final List<String> SLOTS = List.of("A", "B");
    static final int RADIUS = 20;
    static final int MAX_TARGETS = 50;

    private final GameAccess access;
    private final WarService war;
    private final FarmTemplateRepository templateRepository;
    private final FarmResultRepository resultRepository;
    private final GameVillageRepository villageRepository;
    private final GameCommandRepository commandRepository;

    @Transactional(readOnly = true)
    public FarmResponse farm(String authorizationHeader, UUID villageId) {
        return view(access.ownVillage(authorizationHeader, villageId));
    }

    @Transactional
    public FarmResponse saveTemplate(String authorizationHeader, UUID villageId, String slot, Map<String, Integer> raw) {
        VillageContext context = access.ownVillage(authorizationHeader, villageId);
        String key = slot(slot);
        Map<UnitType, Integer> units = WarService.parseUnits(raw);
        if (units.containsKey(UnitType.HERO) || units.containsKey(UnitType.EMISSARY)) {
            throw GameException.badRequest("FARM_UNIT_NOT_ALLOWED", "Herói e Emissário não saqueiam pelo assistente.");
        }
        if (units.values().stream().anyMatch(amount -> amount > 100_000)) {
            throw GameException.badRequest("COMMAND_INVALID_AMOUNT", "Quantidade inválida.");
        }
        UUID playerId = context.player().getId();
        FarmTemplate template = templateRepository.findByPlayerIdAndSlot(playerId, key)
                .orElseGet(() -> FarmTemplate.builder().playerId(playerId).slot(key).build());
        template.getUnits().clear();
        template.getUnits().putAll(units);
        templateRepository.save(template);
        return view(context);
    }

    @Transactional
    public CommandResponse send(String authorizationHeader, UUID villageId, FarmSendRequest request) {
        VillageContext context = access.ownVillage(authorizationHeader, villageId);
        String key = slot(request.slot());
        Map<UnitType, Integer> units = templateRepository.findByPlayerIdAndSlot(context.player().getId(), key)
                .map(FarmTemplate::getUnits)
                .orElse(Map.of());
        if (units.isEmpty()) {
            throw GameException.badRequest("FARM_TEMPLATE_EMPTY", "Monte o modelo " + key + " antes de saquear.");
        }
        GameVillage target = villageRepository.findById(request.targetVillageId())
                .filter(village -> village.getWorldId().equals(context.village().getWorldId()))
                .orElseThrow(GameAccess::villageNotFound);
        if (target.getPlayerId() != null) {
            throw GameException.badRequest("FARM_NOT_BARBARIAN", "O assistente de saque só ataca aldeias bárbaras.");
        }
        return war.send(authorizationHeader, villageId,
                new SendCommandRequest(target.getId(), CommandType.ATTACK.name(), names(units), null));
    }

    private FarmResponse view(VillageContext context) {
        GameVillage origin = context.village();
        UUID playerId = context.player().getId();
        Map<String, FarmTemplate> templates = templateRepository.findAllByPlayerId(playerId).stream()
                .collect(Collectors.toMap(FarmTemplate::getSlot, Function.identity()));

        List<GameVillage> barbarians = villageRepository.findAllByWorldIdAndXBetweenAndYBetween(
                        origin.getWorldId(), origin.getX() - RADIUS, origin.getX() + RADIUS,
                        origin.getY() - RADIUS, origin.getY() + RADIUS).stream()
                .filter(village -> village.getPlayerId() == null)
                .sorted(Comparator.<GameVillage>comparingDouble(village -> distance(origin, village))
                        .thenComparing(GameVillage::getY)
                        .thenComparing(GameVillage::getX))
                .limit(MAX_TARGETS)
                .toList();
        Map<UUID, FarmResult> results = barbarians.isEmpty() ? Map.of()
                : resultRepository.findAllByPlayerIdAndTargetVillageIdIn(playerId,
                        barbarians.stream().map(GameVillage::getId).toList()).stream()
                .collect(Collectors.toMap(FarmResult::getTargetVillageId, Function.identity()));
        Map<UUID, Long> onTheWay = commandRepository
                .findByOriginVillageIdOrTargetVillageIdOrderByArrivesAtAsc(origin.getId(), origin.getId()).stream()
                .filter(command -> command.getType() == CommandType.ATTACK && command.getOriginVillageId().equals(origin.getId()))
                .collect(Collectors.groupingBy(GameCommand::getTargetVillageId, Collectors.counting()));

        Map<UnitType, Integer> slotA = units(templates.get("A"));
        Map<UnitType, Integer> slotB = units(templates.get("B"));
        double speed = context.world().getUnitSpeed();
        double factor = VillageEngine.travelFactor(origin);
        List<FarmTargetResponse> targets = new ArrayList<>();
        for (GameVillage village : barbarians) {
            double distance = distance(origin, village);
            FarmResult result = results.get(village.getId());
            targets.add(new FarmTargetResponse(
                    village.getId(), village.getName(), village.getX(), village.getY(), village.getPoints(),
                    Math.round(distance * 10) / 10.0,
                    result == null ? null : result.getAttackedAt(),
                    result == null ? null : result.getOutcome(),
                    result == null ? null : result.getLoot(),
                    result == null ? null : result.getCapacity(),
                    onTheWay.getOrDefault(village.getId(), 0L).intValue(),
                    travel(slotA, distance, speed, factor),
                    travel(slotB, distance, speed, factor)));
        }

        Map<String, Integer> home = new LinkedHashMap<>();
        for (UnitType unit : UnitType.values()) {
            if (unit != UnitType.HERO && unit != UnitType.EMISSARY) {
                home.put(unit.name(), origin.unitCount(unit));
            }
        }
        List<FarmTemplateResponse> templateResponses = SLOTS.stream()
                .map(slot -> {
                    Map<UnitType, Integer> units = units(templates.get(slot));
                    long carry = units.entrySet().stream()
                            .mapToLong(entry -> (long) entry.getKey().carry() * entry.getValue()).sum();
                    return new FarmTemplateResponse(slot, names(units), carry);
                })
                .toList();
        return new FarmResponse(templateResponses, home, targets);
    }

    private static Long travel(Map<UnitType, Integer> units, double distance, double speed, double factor) {
        return units.isEmpty() ? null : Math.round(CombatResolver.travelMillis(units, distance, speed) * factor);
    }

    private static Map<UnitType, Integer> units(FarmTemplate template) {
        return template == null || template.getUnits().isEmpty() ? Map.of() : new EnumMap<>(template.getUnits());
    }

    private static Map<String, Integer> names(Map<UnitType, Integer> units) {
        Map<String, Integer> names = new LinkedHashMap<>();
        units.forEach((unit, amount) -> names.put(unit.name(), amount));
        return names;
    }

    private static String slot(String raw) {
        String key = raw == null ? "" : raw.trim().toUpperCase();
        if (!SLOTS.contains(key)) {
            throw GameException.badRequest("FARM_INVALID_SLOT", "Modelo inválido: use A ou B.");
        }
        return key;
    }

    private static double distance(GameVillage a, GameVillage b) {
        return CombatResolver.distance(a.getX(), a.getY(), b.getX(), b.getY());
    }
}
