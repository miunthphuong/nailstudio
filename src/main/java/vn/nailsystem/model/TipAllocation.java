package vn.nailsystem.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

@Entity
@Table(name = "tip_allocations")
@Filter(name = "branchTenantScope")
public class TipAllocation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    public Long invoiceId;
    public Long staffId;
    public double amount;

    public TipAllocation() {}
}
