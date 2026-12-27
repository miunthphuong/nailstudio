package vn.nailsystem.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;
import java.time.LocalDateTime;

@Entity
@Table(name = "service_photos")
@Filter(name = "branchTenantScope")
public class ServicePhoto {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    @Column(nullable = false) public Long customerId;
    public Long appointmentId;
    public Long staffId;
    @Column(nullable = false, unique = true, length = 80) public String fileKey;
    @Column(nullable = false, length = 40) public String contentType;
    @Column(length = 500) public String caption;
    @Column(nullable = false) public String uploadedBy;
    @Column(nullable = false) public LocalDateTime uploadedAt;

    public ServicePhoto() {}
}
