package vn.nailsystem.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;
import java.time.LocalDateTime;

@Entity
@Table(name = "time_entries")
@Filter(name = "branchTenantScope")
public class TimeEntry {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    public Long staffId;
    public LocalDateTime clockIn;
    public LocalDateTime clockOut;
    public String method = "PIN";

    public TimeEntry() {}
}
