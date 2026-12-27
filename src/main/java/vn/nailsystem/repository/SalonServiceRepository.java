package vn.nailsystem.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.SalonService;

import java.util.List;

public interface SalonServiceRepository extends JpaRepository<SalonService, Long> {
    List<SalonService> findAllByTenantIdOrderById(String tenantId);
    long countByTenantId(String tenantId);
}
