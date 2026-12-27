package vn.nailsystem.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;
import java.time.LocalDate;
import java.time.LocalTime;

@Entity
@Table(name = "staff_shifts")
@Filter(name = "branchTenantScope")
public class StaffShift {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    @Column(nullable = false) public Long staffId;
    @Column(nullable = false) public LocalDate shiftDate;
    @Column(nullable = false) public LocalTime startTime;
    @Column(nullable = false) public LocalTime endTime;

    public StaffShift() {}
}
