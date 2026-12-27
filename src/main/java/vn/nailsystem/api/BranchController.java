package vn.nailsystem.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import vn.nailsystem.model.Branch;
import vn.nailsystem.model.UserAccount;
import vn.nailsystem.repository.BranchRepository;
import vn.nailsystem.repository.UserAccountRepository;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

@RestController
public class BranchController {
    private static final Pattern HEX_COLOR = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    private final BranchRepository branches;
    private final UserAccountRepository accounts;
    private final BranchContext branchContext;
    private final String publicTenantId;

    public BranchController(BranchRepository branches, UserAccountRepository accounts, BranchContext branchContext,
                            @Value("${app.bootstrap.tenant-id:nail-studio}") String publicTenantId) {
        this.branches = branches;
        this.accounts = accounts;
        this.branchContext = branchContext;
        this.publicTenantId = publicTenantId;
    }

    @GetMapping("/api/branches")
    @PreAuthorize("permitAll()")
    public List<BranchView> list(Authentication authentication) {
        String tenantId = publicTenantId;
        if (authentication != null && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getName())) {
            UserAccount account = accounts.findByEmailIgnoreCase(authentication.getName()).orElseThrow();
            tenantId = account.tenantId;
            if (!"ADMIN".equals(account.role))
                return List.of(view(branchContext.currentBranch()));
        }
        return branches.findAllByTenantIdAndActiveTrueOrderByPrimaryBranchDescNameAsc(tenantId)
                .stream().map(BranchController::view).toList();
    }

    @PatchMapping("/api/branches/{branchId}/color")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public BranchView updateColor(@PathVariable String branchId, @RequestBody BranchColorRequest request,
                                  Authentication authentication) {
        UserAccount account = accounts.findByEmailIgnoreCase(authentication.getName()).orElseThrow();
        Branch branch = branches.findByIdAndTenantIdAndActiveTrue(branchId, account.tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy chi nhánh"));
        String color = normalizeColor(request.color());
        if (branches.existsByTenantIdAndColorIgnoreCaseAndIdNot(account.tenantId, color, branch.id))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mỗi chi nhánh phải có màu riêng");
        branch.color = color;
        return view(branches.save(branch));
    }

    private static String normalizeColor(String color) {
        if (color == null || !HEX_COLOR.matcher(color).matches())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Màu chi nhánh không hợp lệ");
        return color.toUpperCase(Locale.ROOT);
    }

    private static BranchView view(Branch branch) {
        return new BranchView(branch.id, branch.code, branch.name, branch.city, branch.primaryBranch, branch.color);
    }

    public record BranchColorRequest(String color) {}

    public record BranchView(String id, String code, String name, String city, boolean primary, String color) {}
}
