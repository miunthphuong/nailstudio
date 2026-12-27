package vn.nailsystem.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.StaffMember;

import java.util.List;

public interface StaffRepository extends JpaRepository<StaffMember, Long> {
    List<StaffMember> findAllByTenantIdOrderById(String tenantId);
}
