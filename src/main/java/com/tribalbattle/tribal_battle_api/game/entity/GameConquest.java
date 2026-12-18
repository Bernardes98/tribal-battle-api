package com.tribalbattle.tribal_battle_api.game.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

/** A village changing hands, with names and tribes as they were at that moment. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_conquest")
public class GameConquest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    @Column(name = "village_id", nullable = false)
    private UUID villageId;

    @Column(name = "village_name", nullable = false, length = 60)
    private String villageName;

    @Column(nullable = false)
    private Integer x;

    @Column(nullable = false)
    private Integer y;

    @Column(nullable = false)
    private Integer points;

    @Column(name = "new_owner_id", nullable = false)
    private UUID newOwnerId;

    @Column(name = "new_owner_name", nullable = false, length = 60)
    private String newOwnerName;

    @Column(name = "new_tribe_id")
    private UUID newTribeId;

    @Column(name = "new_tribe_tag", length = 20)
    private String newTribeTag;

    /** Null when the village was barbarian. */
    @Column(name = "old_owner_id")
    private UUID oldOwnerId;

    @Column(name = "old_owner_name", length = 60)
    private String oldOwnerName;

    @Column(name = "old_tribe_id")
    private UUID oldTribeId;

    @Column(name = "old_tribe_tag", length = 20)
    private String oldTribeTag;

    @Column(name = "conquered_at", nullable = false)
    private Instant conqueredAt;
}
