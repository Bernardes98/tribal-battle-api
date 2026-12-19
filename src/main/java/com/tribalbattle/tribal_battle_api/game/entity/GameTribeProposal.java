package com.tribalbattle.tribal_battle_api.game.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * An alliance or non-aggression pact one tribe offered another. When the other tribe accepts,
 * both tribes mark each other with that type and the proposal is removed.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_tribe_proposal")
public class GameTribeProposal {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** The tribe that offered the pact. */
    @Column(name = "tribe_id", nullable = false)
    private UUID tribeId;

    /** The tribe it was offered to. */
    @Column(name = "other_tribe_id", nullable = false)
    private UUID otherTribeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private GameTribeRelation.Type type;

    @Column(name = "proposed_by", nullable = false, length = 50)
    private String proposedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
