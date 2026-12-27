CREATE TABLE branches (
    id VARCHAR(180) PRIMARY KEY,
    tenant_id VARCHAR(120) NOT NULL,
    code VARCHAR(40) NOT NULL,
    data_tenant_id VARCHAR(180) NOT NULL,
    name VARCHAR(120) NOT NULL,
    city VARCHAR(120),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    primary_branch BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_branch_tenant_code UNIQUE (tenant_id, code),
    CONSTRAINT uq_branch_data_tenant UNIQUE (data_tenant_id)
);

CREATE INDEX idx_branches_tenant_active ON branches (tenant_id, active);
