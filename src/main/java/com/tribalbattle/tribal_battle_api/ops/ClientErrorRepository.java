package com.tribalbattle.tribal_battle_api.ops;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClientErrorRepository extends JpaRepository<ClientError, UUID> {

    Optional<ClientError> findByFingerprint(String fingerprint);

    List<ClientError> findAllByResolvedAtIsNullOrderByLastSeenDesc(Pageable pageable);

    List<ClientError> findAllByResolvedAtIsNotNullOrderByLastSeenDesc(Pageable pageable);

    long countByResolvedAtIsNull();
}
