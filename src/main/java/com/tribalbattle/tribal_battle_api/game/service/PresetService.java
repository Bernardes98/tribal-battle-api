package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.PresetDtos.PresetRequest;
import com.tribalbattle.tribal_battle_api.game.dto.PresetDtos.PresetResponse;
import com.tribalbattle.tribal_battle_api.game.dto.PresetDtos.PresetsResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTroopPreset;
import com.tribalbattle.tribal_battle_api.game.repository.GameTroopPresetRepository;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Collator;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Troop presets: named groups of troops ("Saque leve", "Nobre + escolta") saved per player and
 * used in any of their villages to fill the send form with one click.
 */
@Service
@RequiredArgsConstructor
public class PresetService {

    public static final int MAX_PRESETS = 20;
    public static final int MAX_NAME = 30;
    public static final int MAX_AMOUNT = 100_000;

    private final GameAccess access;
    private final GameTroopPresetRepository repository;

    @Transactional(readOnly = true)
    public PresetsResponse list(String authorizationHeader, UUID worldId) {
        return response(player(authorizationHeader, worldId));
    }

    @Transactional
    public PresetsResponse create(String authorizationHeader, UUID worldId, PresetRequest request) {
        GamePlayer player = player(authorizationHeader, worldId);
        if (repository.countByPlayerId(player.getId()) >= MAX_PRESETS) {
            throw GameException.conflict("PRESET_LIMIT", "Você já tem " + MAX_PRESETS + " predefinições. Apague alguma antes.");
        }
        String name = name(request.name());
        requireFreeName(player, name, null);
        repository.save(GameTroopPreset.builder()
                .playerId(player.getId())
                .name(name)
                .units(units(request.units()))
                .createdAt(access.now())
                .build());
        return response(player);
    }

    @Transactional
    public PresetsResponse update(String authorizationHeader, UUID worldId, UUID presetId, PresetRequest request) {
        GamePlayer player = player(authorizationHeader, worldId);
        GameTroopPreset preset = own(player, presetId);
        String name = name(request.name());
        requireFreeName(player, name, presetId);
        preset.setName(name);
        preset.getUnits().clear();
        preset.getUnits().putAll(units(request.units()));
        return response(player);
    }

    @Transactional
    public PresetsResponse delete(String authorizationHeader, UUID worldId, UUID presetId) {
        GamePlayer player = player(authorizationHeader, worldId);
        repository.delete(own(player, presetId));
        repository.flush();
        return response(player);
    }

    private GamePlayer player(String authorizationHeader, UUID worldId) {
        return access.requirePlayer(access.requireUser(authorizationHeader), worldId);
    }

    private GameTroopPreset own(GamePlayer player, UUID presetId) {
        return repository.findById(presetId)
                .filter(preset -> preset.getPlayerId().equals(player.getId()))
                .orElseThrow(() -> GameException.notFound("PRESET_NOT_FOUND", "Predefinição não encontrada."));
    }

    private static String name(String raw) {
        String name = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw GameException.badRequest("PRESET_BAD_NAME", "Dê um nome de 1 a " + MAX_NAME + " letras.");
        }
        return name;
    }

    private void requireFreeName(GamePlayer player, String name, UUID except) {
        boolean taken = repository.findAllByPlayerId(player.getId()).stream()
                .anyMatch(preset -> !preset.getId().equals(except) && preset.getName().equalsIgnoreCase(name));
        if (taken) {
            throw GameException.conflict("PRESET_NAME_TAKEN", "Você já tem uma predefinição com esse nome.");
        }
    }

    private static Map<UnitType, Integer> units(Map<String, Integer> raw) {
        Map<UnitType, Integer> units = WarService.parseUnits(raw);
        if (units.isEmpty()) {
            throw GameException.badRequest("PRESET_EMPTY", "Escolha pelo menos uma tropa.");
        }
        if (units.values().stream().anyMatch(amount -> amount > MAX_AMOUNT)) {
            throw GameException.badRequest("COMMAND_INVALID_AMOUNT", "No máximo " + MAX_AMOUNT + " de cada tropa.");
        }
        return new EnumMap<>(units);
    }

    private PresetsResponse response(GamePlayer player) {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("pt-BR"));
        collator.setStrength(Collator.PRIMARY);
        List<PresetResponse> presets = repository.findAllByPlayerId(player.getId()).stream()
                .sorted(Comparator.comparing(GameTroopPreset::getName, collator))
                .map(PresetService::toResponse)
                .toList();
        return new PresetsResponse(presets, MAX_PRESETS);
    }

    private static PresetResponse toResponse(GameTroopPreset preset) {
        Map<String, Integer> units = new LinkedHashMap<>();
        new EnumMap<>(preset.getUnits()).forEach((unit, amount) -> units.put(unit.name(), amount));
        return new PresetResponse(preset.getId(), preset.getName(), units);
    }
}
