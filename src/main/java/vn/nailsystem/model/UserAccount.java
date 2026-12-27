package vn.nailsystem.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "user_accounts", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "email"}))
public class UserAccount {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    @Column(nullable = false) public String email;
    @Column(nullable = false, length = 100) public String passwordHash;
    @Column(nullable = false, length = 32) public String role = "ADMIN";
    @Column(nullable = false) public boolean enabled = true;
    public Long staffId;
    public Long customerId;
    @Column(nullable = false) public LocalDateTime createdAt = LocalDateTime.now();
    @Column(nullable = false) public int failedLoginAttempts;
    public LocalDateTime lockedUntil;
    public LocalDateTime lastLoginAt;

    public UserAccount() {}
}
