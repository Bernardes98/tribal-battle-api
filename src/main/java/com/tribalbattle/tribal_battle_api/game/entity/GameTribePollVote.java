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
import java.time.Instant;
import java.util.UUID;

/** One option one member picked. A member has one row per option chosen. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@IdClass(GameTribePollVote.Key.class)
@Table(name = "game_tribe_poll_vote")
public class GameTribePollVote {

    @Id
    @Column(name = "poll_id")
    private UUID pollId;

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Id
    @Column(name = "option_id")
    private UUID optionId;

    @Column(name = "player_name", nullable = false, length = 50)
    private String playerName;

    @Column(name = "voted_at", nullable = false)
    private Instant votedAt;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private UUID pollId;
        private UUID playerId;
        private UUID optionId;
    }
}
