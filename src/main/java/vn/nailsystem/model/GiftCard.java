package vn.nailsystem.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

@Entity
@Table(name = "gift_cards", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "code"}))
@Filter(name = "branchTenantScope")
public class GiftCard {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    @Column(nullable = false) public String code;
    public double balance;
    public String customerName;
    public boolean active = true;

    public GiftCard() {}
    public GiftCard(String code, double balance, String customerName) {
        this.code = code; this.balance = balance; this.customerName = customerName;
    }
}
