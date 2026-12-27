package vn.nailsystem.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.UserAccount;
import java.util.Optional;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {
    Optional<UserAccount> findByEmailIgnoreCase(String email);
    boolean existsByRole(String role);
}
