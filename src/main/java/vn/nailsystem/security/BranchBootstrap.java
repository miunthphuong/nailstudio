package vn.nailsystem.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.nailsystem.model.Branch;
import vn.nailsystem.model.SalonService;
import vn.nailsystem.repository.BranchRepository;
import vn.nailsystem.repository.SalonServiceRepository;

import java.util.List;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class BranchBootstrap implements ApplicationRunner {
    private final BranchRepository branches;
    private final SalonServiceRepository services;
    private final String tenantId;

    public BranchBootstrap(BranchRepository branches, SalonServiceRepository services,
                           @Value("${app.bootstrap.tenant-id:nail-studio}") String tenantId) {
        this.branches = branches;
        this.services = services;
        this.tenantId = tenantId;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Branch main = ensureBranch("main", tenantId, "Main Branch", "#BA7D6B", true);
        Branch second = ensureBranch("branch-2", tenantId + ":branch-2", "Branch 2", "#6D8E78", false);
        Branch third = ensureBranch("branch-3", tenantId + ":branch-3", "Branch 3", "#6D7F9A", false);
        copyServices(main, second);
        copyServices(main, third);
    }

    private Branch ensureBranch(String code, String dataTenantId, String name, String color, boolean primary) {
        return branches.findByTenantIdAndCodeAndActiveTrue(tenantId, code).orElseGet(() -> {
            Branch branch = new Branch(tenantId, code, dataTenantId, name, null, color, primary);
            return branches.save(branch);
        });
    }

    private void copyServices(Branch source, Branch target) {
        if (services.countByTenantId(target.dataTenantId) > 0) return;
        List<SalonService> sourceServices = services.findAllByTenantIdOrderById(source.dataTenantId);
        for (SalonService sourceService : sourceServices) {
            SalonService copy = new SalonService(sourceService.category, sourceService.name,
                    sourceService.durationMins, sourceService.price);
            copy.tenantId = target.dataTenantId;
            copy.commissionRate = sourceService.commissionRate;
            copy.active = sourceService.active;
            services.save(copy);
        }
    }
}
