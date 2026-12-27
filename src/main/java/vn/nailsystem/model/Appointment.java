package vn.nailsystem.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;
import java.time.LocalDateTime;

@Entity
@Table(name = "appointments")
@Filter(name = "branchTenantScope")
public class Appointment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    public Long customerId;
    public Long staffId;
    public Long serviceId;
    public LocalDateTime startTime;
    public LocalDateTime endTime;
    public LocalDateTime checkedInAt;
    public String status = "BOOKED";
    public boolean requested;
    public String source = "WALK_IN";
    public String groupName;

    public Appointment() {}
}
