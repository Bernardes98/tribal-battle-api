package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.SettingsDtos.PlayerSettings;
import com.tribalbattle.tribal_battle_api.game.dto.SettingsDtos.SettingsRequest;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Stores each player's alert, sound and display preferences. */
@Slf4j
@Service
@RequiredArgsConstructor
public class SettingsService {

    public static final Set<String> SOUNDS = Set.of("OFF", "ATTACKS", "ALL");

    private final GameAccess access;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public PlayerSettings settings(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        return read(access.requirePlayer(user, worldId));
    }

    @Transactional
    public PlayerSettings update(String authorizationHeader, UUID worldId, SettingsRequest request) {
        AppUser user = access.requireUser(authorizationHeader);
        GamePlayer player = access.requirePlayer(user, worldId);
        if (request == null) {
            throw GameException.badRequest("SETTINGS_EMPTY", "Nada para salvar.");
        }
        PlayerSettings now = read(player);
        String sound = now.sound();
        if (request.sound() != null) {
            sound = request.sound().trim().toUpperCase(Locale.ROOT);
            if (!SOUNDS.contains(sound)) {
                throw GameException.badRequest("SETTINGS_SOUND", "Som deve ser OFF, ATTACKS ou ALL.");
            }
        }
        PlayerSettings next = new PlayerSettings(
                or(request.attacks(), now.attacks()),
                or(request.tribe(), now.tribe()),
                or(request.expedition(), now.expedition()),
                or(request.chat(), now.chat()),
                or(request.reports(), now.reports()),
                or(request.builds(), now.builds()),
                sound,
                or(request.reducedMotion(), now.reducedMotion()));
        player.setSettings(objectMapper.writeValueAsString(next));
        return next;
    }

    /** The stored preferences, or the defaults when there are none or they cannot be read. */
    PlayerSettings read(GamePlayer player) {
        if (player.getSettings() == null || player.getSettings().isBlank()) {
            return PlayerSettings.DEFAULTS;
        }
        try {
            PlayerSettings stored = objectMapper.readValue(player.getSettings(), PlayerSettings.class);
            return SOUNDS.contains(stored.sound()) ? stored : new PlayerSettings(stored.attacks(), stored.tribe(), stored.expedition(),
                    stored.chat(), stored.reports(), stored.builds(), "OFF", stored.reducedMotion());
        } catch (RuntimeException exception) {
            log.warn("Unreadable settings for player {}", player.getId(), exception);
            return PlayerSettings.DEFAULTS;
        }
    }

    private static boolean or(Boolean value, boolean fallback) {
        return value == null ? fallback : value;
    }
}
