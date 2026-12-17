package com.tribalbattle.tribal_battle_api.game.entity;

import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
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

/** Wounded units lying in a village's Healing House until they heal. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_village_wounded")
public class WoundedGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "village_id", nullable = false)
    private GameVillage village;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private UnitType unit;

    @Column(nullable = false)
    private Integer amount;

    @Column(name = "wounded_at", nullable = false)
    private Instant woundedAt;

    @Column(name = "heals_at", nullable = false)
    private Instant healsAt;
}
