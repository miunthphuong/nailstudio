package vn.nailsystem.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

@Entity
@Table(name = "services")
@Filter(name = "branchTenantScope")
public class SalonService {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    public String category;
    public String name;
    public int durationMins;
    public double price;
    public double commissionRate = 0.4;
    public boolean active = true;

    public SalonService() {}
    public SalonService(String category, String name, int durationMins, double price) {
        this.category = category; this.name = name; this.durationMins = durationMins; this.price = price;
    }
}
