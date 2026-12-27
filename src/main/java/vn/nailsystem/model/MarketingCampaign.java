package vn.nailsystem.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;
import java.time.LocalDateTime;

@Entity
@Table(name = "marketing_campaigns")
@Filter(name = "branchTenantScope")
public class MarketingCampaign {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    public String name;
    public String segment;
    @Column(length = 2000) public String messageTemplate;
    public String channel = "SMS";
    public String status = "DRAFT";
    public LocalDateTime scheduledAt;
    public int audienceSize;
    public int conversionCount;

    public MarketingCampaign() {}
}
