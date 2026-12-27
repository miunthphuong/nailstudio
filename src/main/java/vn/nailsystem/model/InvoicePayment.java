package vn.nailsystem.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

@Entity
@Table(name = "invoice_payments")
@Filter(name = "branchTenantScope")
public class InvoicePayment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    public Long invoiceId;
    public String paymentMethod;
    public double amount;
    public String giftCardCode;

    public InvoicePayment() {}
}
