package vn.nailsystem.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

@Entity
@Table(name = "invoice_lines")
@Filter(name = "branchTenantScope")
public class InvoiceLine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    public Long invoiceId;
    public Long appointmentId;
    public Long customerId;
    public Long serviceId;
    public Long staffId;
    public double amount;
    public double tipAmount;
    public double commissionAmount;

    public InvoiceLine() {}
}
