package com.tribalbattle.tribal_battle_api.game.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/** The season frames an account chose to show, in every world. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "account_cosmetic")
public class AccountCosmetic {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "profile_frame_id")
    private UUID profileFrameId;

    @Column(name = "crest_frame_id")
    private UUID crestFrameId;
}
