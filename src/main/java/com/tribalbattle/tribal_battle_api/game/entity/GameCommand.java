package com.tribalbattle.tribal_battle_api.game.entity;

import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.CommandType;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.MapKeyEnumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * Troops travelling between two villages.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_command")
public class GameCommand {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CommandType type;

    /** Village the troops belong to. */
    @Column(name = "origin_village_id", nullable = false)
    private UUID originVillageId;

    /** Village the troops are walking from. */
    @Column(name = "source_village_id", nullable = false)
    private UUID sourceVillageId;

    /** Village the troops are walking to. */
    @Column(name = "target_village_id", nullable = false)
    private UUID targetVillageId;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    @Column(name = "arrives_at", nullable = false)
    private Instant arrivesAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "trebuchet_target", length = 30)
    private BuildingType trebuchetTarget;

    @Column(name = "loot_wood", nullable = false)
    private Long lootWood;

    @Column(name = "loot_stone", nullable = false)
    private Long lootStone;

    @Column(name = "loot_iron", nullable = false)
    private Long lootIron;

    /** Defender's note on an incoming attack ("Nobre", "Fake"...), shared with the defender's tribe. */
    @Column(length = 30)
    private String label;

    /** Name of who set the label. */
    @Column(name = "label_by", length = 60)
    private String labelBy;

    @Builder.Default
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "game_command_unit", joinColumns = @JoinColumn(name = "command_id"))
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "unit", length = 30)
    @Column(name = "amount", nullable = false)
    private Map<UnitType, Integer> units = new EnumMap<>(UnitType.class);
}
