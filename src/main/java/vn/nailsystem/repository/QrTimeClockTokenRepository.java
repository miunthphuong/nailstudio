package vn.nailsystem.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.nailsystem.model.QrTimeClockToken;
import java.time.LocalDateTime;
import java.util.Optional;

public interface QrTimeClockTokenRepository extends JpaRepository<QrTimeClockToken, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select token from QrTimeClockToken token where token.tokenHash = :hash and token.consumedAt is null")
    Optional<QrTimeClockToken> findActiveForUpdate(@Param("hash") String hash);
    void deleteByExpiresAtBeforeAndTenantId(LocalDateTime cutoff, String tenantId);
    void deleteByStaffIdAndConsumedAtIsNullAndTenantId(Long staffId, String tenantId);
}
