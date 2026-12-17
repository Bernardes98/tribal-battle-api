package com.tribalbattle.tribal_battle_api.game.entity;

import com.tribalbattle.tribal_battle_api.game.rules.QueueType;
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

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_recruit_order")
public class RecruitOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "village_id", nullable = false)
    private GameVillage village;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private UnitType unit;

    @Enumerated(EnumType.STRING)
    @Column(name = "queue_type", nullable = false, length = 20)
    private QueueType queue;

    @Column(nullable = false)
    private Integer amount;

    @Column(nullable = false)
    private Integer completed;

    @Column(name = "unit_millis", nullable = false)
    private Long unitMillis;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finishes_at", nullable = false)
    private Instant finishesAt;

    /** Gold coins paid for the order (emissaries only). */
    @Builder.Default
    @Column(nullable = false)
    private Integer coins = 0;

    public int remaining() {
        return amount - completed;
    }
}
