package vn.nailsystem.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.FilterDef;
import org.hibernate.annotations.ParamDef;

@Entity
@Table(name = "branches")
@FilterDef(name = "branchTenantScope",
        defaultCondition = "tenant_id = :tenantId",
        parameters = @ParamDef(name = "tenantId", type = String.class),
        applyToLoadByKey = true)
public class Branch {
    @Id
    @Column(length = 180)
    public String id;

    @Column(name = "tenant_id", nullable = false, length = 120)
    public String tenantId;

    @Column(nullable = false, length = 40)
    public String code;

    @Column(name = "data_tenant_id", nullable = false, unique = true, length = 180)
    public String dataTenantId;

    @Column(nullable = false, length = 120)
    public String name;

    @Column(length = 120)
    public String city;

    @Column(nullable = false, length = 7)
    public String color;

    @Column(nullable = false)
    public boolean active = true;

    @Column(name = "primary_branch", nullable = false)
    public boolean primaryBranch;

    public Branch() {}

    public Branch(String tenantId, String code, String dataTenantId, String name, String city, String color,
                  boolean primaryBranch) {
        this.id = tenantId + ":" + code;
        this.tenantId = tenantId;
        this.code = code;
        this.dataTenantId = dataTenantId;
        this.name = name;
        this.city = city;
        this.color = color;
        this.primaryBranch = primaryBranch;
    }
}
