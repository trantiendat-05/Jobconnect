package com.jobconnect.security;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {
    java.util.Optional<RefreshToken> findByTokenHash(String tokenHash);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select t from RefreshToken t where t.tokenHash = :hash")
    java.util.Optional<RefreshToken> findByTokenHashForUpdate(@org.springframework.data.repository.query.Param("hash") String hash);
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update RefreshToken t set t.revokedAt = :now where t.user.id = :userId and t.revokedAt is null")
    int revokeAllActiveByUserId(@org.springframework.data.repository.query.Param("userId") java.util.UUID userId,
                                @org.springframework.data.repository.query.Param("now") java.time.Instant now);
}
