package com.tribalbattle.tribal_battle_api.game.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.util.UUID;

/** What one player did for their side in a war. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@IdClass(GameTribeWarPlayer.Key.class)
@Table(name = "game_tribe_war_player")
public class GameTribeWarPlayer {

    @Id
    @Column(name = "war_id")
    private UUID warId;

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    /** "A" or "B". */
    @Column(nullable = false, length = 1)
    private String side;

    @Column(name = "player_name", nullable = false, length = 50)
    private String playerName;

    @Column(nullable = false)
    private long kills;

    @Column(nullable = false)
    private long loot;

    @Column(nullable = false)
    private int conquests;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private UUID warId;
        private UUID playerId;
    }
}
