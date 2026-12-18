package com.tribalbattle.tribal_battle_api.game.dto;

/** Alert, sound and display preferences. They follow the player to every device. */
public final class SettingsDtos {

    private SettingsDtos() {
    }

    /** Sound: OFF, ATTACKS (only attacks on you and your tribe) or ALL. */
    public record PlayerSettings(
            boolean attacks,
            boolean tribe,
            boolean expedition,
            boolean chat,
            boolean reports,
            boolean builds,
            String sound,
            boolean reducedMotion
    ) {
        public static final PlayerSettings DEFAULTS = new PlayerSettings(true, true, true, true, false, false, "OFF", false);
    }

    /** Every field may be left out (null) to keep its value. */
    public record SettingsRequest(
            Boolean attacks,
            Boolean tribe,
            Boolean expedition,
            Boolean chat,
            Boolean reports,
            Boolean builds,
            String sound,
            Boolean reducedMotion
    ) {
    }
}
