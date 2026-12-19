package com.tribalbattle.tribal_battle_api.auth.repository;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

    Optional<AppUser> findByEmail(String email);

    @org.springframework.data.jpa.repository.Query("""
            select u from AppUser u
            where lower(u.email) like :pattern or lower(u.displayName) like :pattern
            order by u.createdAt desc
            """)
    java.util.List<AppUser> search(@org.springframework.data.repository.query.Param("pattern") String pattern,
                                   org.springframework.data.domain.Pageable pageable);

    long countByBannedUntilAfter(java.time.Instant now);

    boolean existsByEmail(String email);
}
