package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.rules.Crest;

import java.util.List;

public final class ProfileDtos {

    private ProfileDtos() {
    }

    public record CrestDto(String shape, int field, String pattern, int accent, String symbol, int symbolColor) {
        public static CrestDto of(Crest crest) {
            return new CrestDto(crest.shape(), crest.field(), crest.pattern(), crest.accent(), crest.symbol(), crest.symbolColor());
        }
    }

    public record CrestRequest(String shape, Integer field, String pattern, Integer accent, String symbol, Integer symbolColor) {
    }

    /** Any field left null stays as it is. */
    public record ProfileRequest(CrestRequest crest, String motto, String about, List<String> featured, Boolean wallOpen) {
    }

    public record ProfileResponse(java.util.UUID playerId, String name, CrestDto crest, String motto, String about,
                                  List<String> featured, boolean wallOpen, CrestOptions options) {
    }

    public record CrestOptions(List<String> shapes, List<String> patterns, List<String> symbols, int colors,
                               int maxMotto, int maxAbout) {
    }
}
