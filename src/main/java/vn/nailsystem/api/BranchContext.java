package vn.nailsystem.api;

import vn.nailsystem.model.Branch;

public class BranchContext {
    private final ThreadLocal<Branch> current = new ThreadLocal<>();

    public Branch currentBranch() {
        Branch branch = current.get();
        if (branch == null) throw new IllegalStateException("No branch is selected for this request");
        return branch;
    }

    public String currentDataTenantId() {
        return currentBranch().dataTenantId;
    }

    Branch replace(Branch branch) {
        Branch previous = current.get();
        current.set(branch);
        return previous;
    }

    void restore(Branch branch) {
        if (branch == null) current.remove();
        else current.set(branch);
    }
}
