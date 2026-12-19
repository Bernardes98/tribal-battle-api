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
 * A war one tribe declared on another, with its running score. Side A declared it, side B received it.
 * Names and tags are kept so an ended war still reads well after a tribe renames or dissolves.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_tribe_war")
public class GameTribeWar {

    public enum EndReason {
        PEACE,
        DISSOLVED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    @Column(name = "tribe_a", nullable = false)
    private UUID tribeA;

    @Column(name = "tribe_b", nullable = false)
    private UUID tribeB;

    @Column(name = "tag_a", nullable = false, length = 10)
    private String tagA;

    @Column(name = "tag_b", nullable = false, length = 10)
    private String tagB;

    @Column(name = "name_a", nullable = false, length = 60)
    private String nameA;

    @Column(name = "name_b", nullable = false, length = 60)
    private String nameB;

    @Column(name = "declared_by", nullable = false, length = 50)
    private String declaredBy;

    @Column(length = 200)
    private String reason;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "end_reason", length = 20)
    private EndReason endReason;

    /** The tribe that offered peace and waits for the other to accept. */
    @Column(name = "peace_offer_tribe")
    private UUID peaceOfferTribe;

    @Column(name = "attacks_a", nullable = false)
    private int attacksA;

    @Column(name = "attacks_b", nullable = false)
    private int attacksB;

    /** Population of enemy troops side A defeated, attacking or defending. */
    @Column(name = "kills_a", nullable = false)
    private long killsA;

    @Column(name = "kills_b", nullable = false)
    private long killsB;

    @Column(name = "loot_a", nullable = false)
    private long lootA;

    @Column(name = "loot_b", nullable = false)
    private long lootB;

    @Column(name = "conquests_a", nullable = false)
    private int conquestsA;

    @Column(name = "conquests_b", nullable = false)
    private int conquestsB;

    public boolean isActive() {
        return endedAt == null;
    }

    public boolean involves(UUID tribeId) {
        return tribeA.equals(tribeId) || tribeB.equals(tribeId);
    }
}
