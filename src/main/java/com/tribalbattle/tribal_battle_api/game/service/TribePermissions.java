package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeCargo;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeCargoRepository;
import com.tribalbattle.tribal_battle_api.game.rules.TribePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Set;

/** What a member may do: everything for the founder and leaders, their cargo's permissions otherwise. */
@Component
@RequiredArgsConstructor
public class TribePermissions {

    private final GameTribeCargoRepository cargoRepository;

    public Set<TribePermission> of(GameTribeMember member) {
        if (member == null) {
            return EnumSet.noneOf(TribePermission.class);
        }
        if (member.canManage()) {
            return EnumSet.allOf(TribePermission.class);
        }
        if (member.getCargoId() == null) {
            return EnumSet.noneOf(TribePermission.class);
        }
        return cargoRepository.findById(member.getCargoId())
                .filter(cargo -> cargo.getTribeId().equals(member.getTribeId()))
                .map(GameTribeCargo::permissionSet)
                .orElseGet(() -> EnumSet.noneOf(TribePermission.class));
    }

    public boolean has(GameTribeMember member, TribePermission permission) {
        return of(member).contains(permission);
    }

    public void require(GameTribeMember member, TribePermission permission) {
        if (!has(member, permission)) {
            throw GameException.conflict("TRIBE_NOT_LEADER",
                    "Seu cargo não permite " + permission.action() + ". Fale com o fundador.");
        }
    }
}
