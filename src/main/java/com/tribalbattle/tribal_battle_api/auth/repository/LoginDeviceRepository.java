package com.tribalbattle.tribal_battle_api.auth.repository;

import com.tribalbattle.tribal_battle_api.auth.entity.LoginDevice;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LoginDeviceRepository extends JpaRepository<LoginDevice, UUID> {

    Optional<LoginDevice> findByUserIdAndDeviceHash(UUID userId, String deviceHash);

    boolean existsByUserId(UUID userId);
}
