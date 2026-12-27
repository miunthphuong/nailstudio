package vn.nailsystem.security;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.nailsystem.model.StaffMember;
import vn.nailsystem.repository.StaffRepository;

@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class LegacyPinMigration implements ApplicationRunner {
    private final StaffRepository staff;
    private final PasswordEncoder passwords;

    public LegacyPinMigration(StaffRepository staff, PasswordEncoder passwords) {
        this.staff = staff; this.passwords = passwords;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (StaffMember member : staff.findAll()) {
            if ((member.pinHash == null || member.pinHash.isBlank()) && member.legacyPinCode != null && !member.legacyPinCode.isBlank()) {
                member.pinHash = passwords.encode(member.legacyPinCode);
                member.legacyPinCode = null;
                staff.save(member);
            }
        }
    }
}
