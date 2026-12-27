package vn.nailsystem.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.Branch;

import java.util.List;
import java.util.Optional;

public interface BranchRepository extends JpaRepository<Branch, String> {
    List<Branch> findAllByTenantIdAndActiveTrueOrderByPrimaryBranchDescNameAsc(String tenantId);
    Optional<Branch> findByTenantIdAndCodeAndActiveTrue(String tenantId, String code);
    Optional<Branch> findByTenantIdAndDataTenantIdAndActiveTrue(String tenantId, String dataTenantId);
    Optional<Branch> findFirstByTenantIdAndPrimaryBranchTrueAndActiveTrue(String tenantId);
    Optional<Branch> findByIdAndTenantIdAndActiveTrue(String id, String tenantId);
    boolean existsByTenantIdAndColorIgnoreCaseAndIdNot(String tenantId, String color, String id);
}
