package com.tribalbattle.tribal_battle_api.game.entity;

import com.tribalbattle.tribal_battle_api.game.rules.Technology;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** A research level being studied in the Forge or in the Clan Hall. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_research_order")
public class ResearchOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "village_id", nullable = false)
    private GameVillage village;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Technology technology;

    @Column(name = "target_level", nullable = false)
    private Integer targetLevel;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finishes_at", nullable = false)
    private Instant finishesAt;

    @Column(name = "cost_wood", nullable = false)
    private Long costWood;

    @Column(name = "cost_stone", nullable = false)
    private Long costStone;

    @Column(name = "cost_iron", nullable = false)
    private Long costIron;
}
