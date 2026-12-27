package vn.nailsystem.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;
import java.time.LocalDateTime;

@Entity
@Table(name = "time_clock_qr_tokens")
@Filter(name = "branchTenantScope")
public class QrTimeClockToken {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    @Column(nullable = false) public Long staffId;
    @Column(nullable = false, unique = true, length = 64) public String tokenHash;
    @Column(nullable = false) public LocalDateTime expiresAt;
    public LocalDateTime consumedAt;

    public QrTimeClockToken() {}
}
