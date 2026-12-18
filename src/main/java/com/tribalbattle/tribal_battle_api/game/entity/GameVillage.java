package com.tribalbattle.tribal_battle_api.game.entity;

import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.Technology;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_village")
public class GameVillage {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    /** Null for abandoned (barbarian) villages. */
    @Column(name = "player_id")
    private UUID playerId;

    @Column(nullable = false, length = 40)
    private String name;

    @Column(nullable = false)
    private Integer x;

    @Column(nullable = false)
    private Integer y;

    @Column(nullable = false)
    private Double wood;

    @Column(nullable = false)
    private Double stone;

    @Column(nullable = false)
    private Double iron;

    @Builder.Default
    @Column(nullable = false)
    private Double loyalty = 100.0;

    /** Cached from building levels; refreshed whenever the village is synchronized. */
    @Builder.Default
    @Column(nullable = false)
    private Integer points = 0;

    /** Population of own units currently outside the village (travelling or supporting). */
    @Builder.Default
    @Column(name = "away_population", nullable = false)
    private Integer awayPopulation = 0;

    /** Gold coins minted by the Royal Court; spent on emissaries. */
    @Builder.Default
    @Column(nullable = false)
    private Integer coins = 0;

    /** Tribe skill levels of the owner's tribe, copied here so production and combat stay simple. */
    @Builder.Default
    @Column(name = "tribe_harvest", nullable = false)
    private Integer tribeHarvest = 0;

    @Builder.Default
    @Column(name = "tribe_defense", nullable = false)
    private Integer tribeDefense = 0;

    @Builder.Default
    @Column(name = "tribe_attack", nullable = false)
    private Integer tribeAttack = 0;

    /** Build template this village follows on its own, or null. */
    @Column(name = "build_template_id")
    private UUID buildTemplateId;

    @Column(name = "resources_updated_at", nullable = false)
    private Instant resourcesUpdatedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @Builder.Default
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "game_village_building",
            joinColumns = @JoinColumn(name = "village_id")
    )
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "building", length = 30)
    @Column(name = "level", nullable = false)
    private Map<BuildingType, Integer> buildings = new EnumMap<>(BuildingType.class);

    @Builder.Default
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "game_village_unit",
            joinColumns = @JoinColumn(name = "village_id")
    )
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "unit", length = 30)
    @Column(name = "amount", nullable = false)
    private Map<UnitType, Integer> units = new EnumMap<>(UnitType.class);

    @Builder.Default
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "game_village_research",
            joinColumns = @JoinColumn(name = "village_id")
    )
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "technology", length = 30)
    @Column(name = "level", nullable = false)
    private Map<Technology, Integer> research = new EnumMap<>(Technology.class);

    @Builder.Default
    @OneToMany(mappedBy = "village", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("finishesAt ASC")
    private List<ResearchOrder> researchOrders = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "village", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("finishesAt ASC")
    private List<BuildOrder> buildOrders = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "village", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("finishesAt ASC")
    private List<RecruitOrder> recruitOrders = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "village", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("healsAt ASC")
    private List<WoundedGroup> wounded = new ArrayList<>();

    @PrePersist
    public void prePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public int level(BuildingType building) {
        return buildings.getOrDefault(building, 0);
    }

    public int researchLevel(Technology technology) {
        return research.getOrDefault(technology, 0);
    }

    public int coinCount() {
        return coins == null ? 0 : coins;
    }

    public int unitCount(UnitType unit) {
        return units.getOrDefault(unit, 0);
    }
}
