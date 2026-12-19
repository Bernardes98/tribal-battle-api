package com.tribalbattle.tribal_battle_api.game.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_tribe")
public class GameTribe {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    @Column(nullable = false, length = 40)
    private String name;

    @Column(nullable = false, length = 6)
    private String tag;

    @Column(nullable = false, length = 2000)
    private String description;

    /** Resources donated by members and not yet spent on skills. */
    @Builder.Default
    @Column(nullable = false)
    private long treasury = 0;

    @Builder.Default
    @Column(name = "skill_harvest", nullable = false)
    private int skillHarvest = 0;

    @Builder.Default
    @Column(name = "skill_defense", nullable = false)
    private int skillDefense = 0;

    @Builder.Default
    @Column(name = "skill_attack", nullable = false)
    private int skillAttack = 0;

    /** Open to applications from players without a tribe. */
    @Builder.Default
    @Column(nullable = false)
    private boolean recruiting = false;

    /** Coat of arms in {@code Crest.format()}; null until the tribe picks one. */
    @Column(length = 80)
    private String crest;

    /** Whether the suggested cargos were created for this tribe already. */
    @Builder.Default
    @Column(name = "cargos_seeded", nullable = false)
    private boolean cargosSeeded = false;

    /** What the tribe is looking for, shown to applicants. */
    @Column(name = "recruit_text", length = 300)
    private String recruitText;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    public void prePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
