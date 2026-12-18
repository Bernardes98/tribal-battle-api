package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.rules.Crest;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CrestTest {

    @Test
    void formatsAndParsesBack() {
        Crest crest = Crest.of("kite", 2, "chevron", 5, "wolf", 7);
        assertThat(crest).isEqualTo(new Crest("KITE", 2, "CHEVRON", 5, "WOLF", 7));
        assertThat(Crest.parse(crest.format(), UUID.randomUUID())).isEqualTo(crest);
    }

    @Test
    void rejectsUnknownPartsAndColours() {
        assertThat(Crest.of("STAR", 1, "PLAIN", 2, "AXE", 3)).isNull();
        assertThat(Crest.of("HEATER", 8, "PLAIN", 2, "AXE", 3)).isNull();
        assertThat(Crest.of("HEATER", 1, "PLAIN", null, "AXE", 3)).isNull();
        assertThat(Crest.of("HEATER", 1, "DRAGON", 2, "AXE", 3)).isNull();
    }

    @Test
    void brokenOrMissingFallsBackToAStableDefault() {
        UUID id = UUID.fromString("12345678-1234-1234-1234-123456789abc");
        Crest fallback = Crest.defaultFor(id);
        assertThat(Crest.parse(null, id)).isEqualTo(fallback);
        assertThat(Crest.parse("HEATER:x:PLAIN", id)).isEqualTo(fallback);
        assertThat(Crest.defaultFor(id)).isEqualTo(fallback);
        assertThat(Crest.of(fallback.shape(), fallback.field(), fallback.pattern(), fallback.accent(), fallback.symbol(),
                fallback.symbolColor())).isEqualTo(fallback);
        assertThat(fallback.accent()).isNotEqualTo(fallback.field());
    }

    @Test
    void defaultSymbolsStandOutFromTheField() {
        for (int i = 0; i < 500; i++) {
            Crest crest = Crest.defaultFor(UUID.randomUUID());
            assertThat(crest.symbolColor()).isNotEqualTo(crest.field());
            if (crest.field() == 5 || crest.field() == 7) {
                assertThat(crest.symbolColor()).isEqualTo(4);
            }
        }
    }
}
