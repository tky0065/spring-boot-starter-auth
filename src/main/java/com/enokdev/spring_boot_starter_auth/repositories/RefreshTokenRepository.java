package com.enokdev.spring_boot_starter_auth.repositories;

import com.enokdev.spring_boot_starter_auth.entities.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Marque le refresh token comme utilisé s'il ne l'est pas déjà et n'est pas révoqué.
     *
     * @return 1 si ce refresh token vient d'être utilisé, 0 si un autre usage ou une révocation l'a précédé
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken r set r.usedAt = :now where r.id = :id and r.usedAt is null and r.revokedAt is null")
    int markUsed(@Param("id") Long id, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken r set r.revokedAt = :now where r.lineageId = :lineageId and r.revokedAt is null")
    int revokeLineage(@Param("lineageId") String lineageId, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from RefreshToken r where r.lineageId = :lineageId and r.expiresAt <= :now")
    int deleteExpiredInLineage(@Param("lineageId") String lineageId, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from RefreshToken r where r.lineageId = :lineageId"
            + " and (r.usedAt is not null or r.expiresAt <= :now)")
    int deleteUsedOrExpiredInLineage(@Param("lineageId") String lineageId, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken r set r.revokedAt = :now where r.user.id = :userId and r.revokedAt is null")
    int revokeAllOfUser(@Param("userId") Long userId, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from RefreshToken r where r.user.id = :userId"
            + " and (r.usedAt is not null or r.expiresAt <= :now)")
    int deleteUsedOrExpiredOfUser(@Param("userId") Long userId, @Param("now") Instant now);
}
