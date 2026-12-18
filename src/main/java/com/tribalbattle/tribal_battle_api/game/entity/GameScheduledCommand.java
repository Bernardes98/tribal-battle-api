package com.tribalbattle.tribal_battle_api.game.entity;

import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.MapKeyEnumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/** An attack or support the server sends on the player's behalf at a set time. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_scheduled_command")
public class GameScheduledCommand {

    public enum Status { PENDING, SENT, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "origin_village_id", nullable = false)
    private UUID originVillageId;

    @Column(name = "target_village_id", nullable = false)
    private UUID targetVillageId;

    /** ATTACK or SUPPORT. */
    @Column(nullable = false, length = 10)
    private String type;

    @Column(name = "trebuchet_target", length = 30)
    private String trebuchetTarget;

    @Column(name = "send_at", nullable = false)
    private Instant sendAt;

    /** The landing time the player asked for, when they planned by arrival. */
    @Column(name = "arrive_at")
    private Instant arriveAt;

    @jakarta.persistence.Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private Status status = Status.PENDING;

    @Column(length = 200)
    private String error;

    @Column(name = "command_id")
    private UUID commandId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Version
    @Builder.Default
    private long version = 0;

    @Builder.Default
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "game_scheduled_command_unit", joinColumns = @JoinColumn(name = "scheduled_id"))
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "unit", length = 30)
    @Column(name = "amount", nullable = false)
    private Map<UnitType, Integer> units = new EnumMap<>(UnitType.class);
}
