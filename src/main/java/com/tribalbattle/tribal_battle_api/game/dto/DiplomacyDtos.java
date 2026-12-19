package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.TribeRef;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class DiplomacyDtos {

    private DiplomacyDtos() {
    }

    /**
     * One other tribe and how the two see each other. {@code ours} is how this tribe marked it,
     * {@code theirs} how it marked this tribe; {@code mutual} when both chose the same.
     */
    public record RelationRow(TribeRef tribe, String ours, String theirs, boolean mutual) {
    }

    public record Proposal(UUID id, TribeRef tribe, String type, String proposedBy, Instant createdAt) {
    }

    public record DiplomacyResponse(
            boolean canEdit,
            List<RelationRow> relations,
            List<Proposal> received,
            List<Proposal> sent
    ) {
    }

    public record ProposeRequest(@NotNull UUID otherTribeId, @NotNull String type) {
    }
}
