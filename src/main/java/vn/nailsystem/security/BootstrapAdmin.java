package vn.nailsystem.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.LocalDateTime;
import vn.nailsystem.model.UserAccount;
import vn.nailsystem.repository.UserAccountRepository;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class BootstrapAdmin implements ApplicationRunner {
    private final UserAccountRepository accounts;
    private final PasswordEncoder passwords;
    private final String email;
    private final String password;
    private final String tenantId;
    private final Environment environment;
    private final Clock clock;

    public BootstrapAdmin(UserAccountRepository accounts, PasswordEncoder passwords,
                          @Value("${app.bootstrap.admin-email:}") String email,
                          @Value("${app.bootstrap.admin-password:}") String password,
                          @Value("${app.bootstrap.tenant-id:nail-studio}") String tenantId, Environment environment, Clock clock) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.email = email;
        this.password = password;
        this.tenantId = tenantId;
        this.environment = environment;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (accounts.existsByRole("ADMIN")) return;
        if (email.isBlank() && password.isBlank()) {
            if (environment.acceptsProfiles(org.springframework.core.env.Profiles.of("prod")))
                throw new IllegalStateException("Production startup requires an admin account or bootstrap admin environment variables");
            return;
        }
        if (email.isBlank() || password.length() < 12)
            throw new IllegalStateException("Bootstrap admin requires an email and a password of at least 12 characters");
        UserAccount admin = new UserAccount();
        admin.email = email.trim().toLowerCase();
        admin.passwordHash = passwords.encode(password);
        admin.role = "ADMIN";
        admin.tenantId = tenantId;
        admin.createdAt = LocalDateTime.now(clock);
        accounts.save(admin);
    }
}
