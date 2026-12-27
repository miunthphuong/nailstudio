package vn.nailsystem.api;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.hibernate.Filter;
import org.hibernate.Session;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.core.annotation.Order;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.filter.OncePerRequestFilter;
import vn.nailsystem.model.Branch;
import vn.nailsystem.model.StaffMember;
import vn.nailsystem.model.UserAccount;
import vn.nailsystem.repository.BranchRepository;
import vn.nailsystem.repository.StaffRepository;
import vn.nailsystem.repository.UserAccountRepository;

import java.io.IOException;

@Component
@Order(SecurityProperties.DEFAULT_FILTER_ORDER + 1)
public class BranchScopeFilter extends OncePerRequestFilter {
    private final EntityManagerFactory entityManagerFactory;
    private final BranchRepository branches;
    private final UserAccountRepository accounts;
    private final StaffRepository staff;
    private final BranchContext branchContext;
    private final String publicTenantId;

    public BranchScopeFilter(EntityManagerFactory entityManagerFactory, BranchRepository branches,
                             UserAccountRepository accounts, StaffRepository staff, BranchContext branchContext,
                             @Value("${app.bootstrap.tenant-id:nail-studio}") String publicTenantId) {
        this.entityManagerFactory = entityManagerFactory;
        this.branches = branches;
        this.accounts = accounts;
        this.staff = staff;
        this.branchContext = branchContext;
        this.publicTenantId = publicTenantId;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith(request.getContextPath() + "/api/")
                || path.equals(request.getContextPath() + "/api/health")
                || path.startsWith(request.getContextPath() + "/api/auth/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        EntityManagerHolder holder = (EntityManagerHolder) TransactionSynchronizationManager.getResource(entityManagerFactory);
        boolean ownsEntityManager = holder == null;
        if (ownsEntityManager) {
            EntityManager entityManager = entityManagerFactory.createEntityManager();
            holder = new EntityManagerHolder(entityManager);
            TransactionSynchronizationManager.bindResource(entityManagerFactory, holder);
        }

        Branch previous = null;
        try {
            Branch branch = resolveBranch(request);
            Session session = holder.getEntityManager().unwrap(Session.class);
            Filter scope = session.enableFilter("branchTenantScope");
            scope.setParameter("tenantId", branch.dataTenantId);
            previous = branchContext.replace(branch);
            chain.doFilter(request, response);
        } catch (BranchAccessDeniedException error) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"message\":\"Branch access denied\"}");
        } finally {
            branchContext.restore(previous);
            if (ownsEntityManager) {
                EntityManagerHolder bound = (EntityManagerHolder) TransactionSynchronizationManager.unbindResource(entityManagerFactory);
                bound.getEntityManager().close();
            }
        }
    }

    private Branch resolveBranch(HttpServletRequest request) {
        UserAccount account = authenticatedAccount();
        String tenantId = account == null ? publicTenantId : account.tenantId;
        String requestedId = request.getHeader("X-Branch-Id");
        if (requestedId == null || requestedId.isBlank()) requestedId = request.getParameter("branchId");

        StaffMember assignedStaff = null;
        if (account != null && !"ADMIN".equals(account.role)) {
            if (account.staffId == null) throw new BranchAccessDeniedException();
            assignedStaff = staff.findById(account.staffId).orElseThrow(BranchAccessDeniedException::new);
        }

        Branch branch;
        if (requestedId != null && !requestedId.isBlank()) {
            branch = branches.findByIdAndTenantIdAndActiveTrue(requestedId, tenantId)
                    .orElseThrow(BranchAccessDeniedException::new);
        } else if (assignedStaff != null) {
            branch = branches.findByTenantIdAndDataTenantIdAndActiveTrue(tenantId, assignedStaff.tenantId)
                    .orElseThrow(BranchAccessDeniedException::new);
        } else {
            branch = branches.findFirstByTenantIdAndPrimaryBranchTrueAndActiveTrue(tenantId)
                    .orElseThrow(BranchAccessDeniedException::new);
        }

        if (assignedStaff != null && !branch.dataTenantId.equals(assignedStaff.tenantId))
            throw new BranchAccessDeniedException();
        return branch;
    }

    private UserAccount authenticatedAccount() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getName())) return null;
        return accounts.findByEmailIgnoreCase(authentication.getName()).orElseThrow(BranchAccessDeniedException::new);
    }

    private static final class BranchAccessDeniedException extends RuntimeException {}
}
