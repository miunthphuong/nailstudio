ALTER TABLE branches
    ADD COLUMN color VARCHAR(7) NOT NULL DEFAULT '#BA7D6B';

UPDATE branches
SET color = CASE code
    WHEN 'main' THEN '#BA7D6B'
    WHEN 'branch-2' THEN '#6D8E78'
    WHEN 'branch-3' THEN '#6D7F9A'
    ELSE '#B28B50'
END;

UPDATE branches
SET name = CASE code
    WHEN 'main' THEN 'Main Branch'
    WHEN 'branch-2' THEN 'Branch 2'
    WHEN 'branch-3' THEN 'Branch 3'
    ELSE name
END
WHERE code IN ('main', 'branch-2', 'branch-3');

ALTER TABLE branches
    ADD CONSTRAINT uq_branch_tenant_color UNIQUE (tenant_id, color);
