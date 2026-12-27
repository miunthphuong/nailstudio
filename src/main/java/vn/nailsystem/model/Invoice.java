package vn.nailsystem.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;
import java.time.LocalDateTime;

@Entity
@Table(name = "invoices")
@Filter(name = "branchTenantScope")
public class Invoice {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    public Long appointmentId;
    public Long customerId;
    public double subtotal;
    public double tax;
    public double discount;
    public double tipAmount;
    public double total;
    public String paymentMethod;
    public String status = "PAID";
    public String serviceSummary;
    public LocalDateTime paidAt = LocalDateTime.now();

    public Invoice() {}
}
