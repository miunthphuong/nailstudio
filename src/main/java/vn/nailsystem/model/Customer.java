package vn.nailsystem.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

@Entity
@Table(name = "customers", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "phone"}))
@Filter(name = "branchTenantScope")
public class Customer {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    public String fullName;
    @Column(nullable = false) public String phone;
    public String email;
    public String birthday;
    public int loyaltyPoints;
    @Column(length = 2000) public String notes;
    public String preferredStaff;
    @Transient public int visits;
    public String favoriteColor;
    public String nailShape;

    public Customer() {}
    public Customer(String fullName, String phone, int loyaltyPoints, String notes) {
        this.fullName = fullName; this.phone = phone; this.loyaltyPoints = loyaltyPoints; this.notes = notes;
    }
}
