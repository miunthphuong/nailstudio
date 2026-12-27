package vn.nailsystem.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

@Entity
@Table(name = "staff_members")
@Filter(name = "branchTenantScope")
public class StaffMember {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    public String name;
    public String phone;
    public String role = "TECHNICIAN";
    public String skills;
    public String pinHash;
    @JsonIgnore
    @Column(name = "pin_code")
    public String legacyPinCode;
    public double commissionRate = 0.4;
    public boolean active = true;
    public int turnsToday;
    public double revenueToday;
    public double tipsToday;
    public boolean clockedIn;

    public StaffMember() {}
    public StaffMember(String name, String skills, double commissionRate) {
        this.name = name; this.skills = skills; this.commissionRate = commissionRate;
    }
}
