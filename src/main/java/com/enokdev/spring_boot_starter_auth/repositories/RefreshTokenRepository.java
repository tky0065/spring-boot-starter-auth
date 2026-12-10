package com.enokdev.spring_boot_starter_auth.repositories;

import com.enokdev.spring_boot_starter_auth.entities.RefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    // Verrou pessimiste : deux rotations concurrentes d'un même token ne peuvent pas réussir toutes deux.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    List<RefreshToken> findByLineageId(String lineageId);
}
