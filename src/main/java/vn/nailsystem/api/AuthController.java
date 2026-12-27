package vn.nailsystem.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import vn.nailsystem.model.UserAccount;
import vn.nailsystem.repository.UserAccountRepository;

import java.util.List;
import java.util.Map;
import java.time.Clock;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserAccountRepository accounts;
    private final PasswordEncoder passwords;
    private final Clock clock;

    public AuthController(UserAccountRepository accounts, PasswordEncoder passwords, Clock clock) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.clock = clock;
    }

    @GetMapping("/csrf")
    public Map<String, String> csrf(org.springframework.security.web.csrf.CsrfToken token) {
        return Map.of("token", token.getToken());
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody LoginInput input, HttpServletRequest request) {
        if (input.email() == null || input.password() == null)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email hoặc mật khẩu không đúng");
        UserAccount account = accounts.findByEmailIgnoreCase(input.email().trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email hoặc mật khẩu không đúng"));
        if (!account.enabled || account.lockedUntil != null && account.lockedUntil.isAfter(LocalDateTime.now(clock)))
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Tài khoản tạm khóa. Vui lòng thử lại sau.");
        if (!passwords.matches(input.password(), account.passwordHash)) {
            account.failedLoginAttempts++;
            if (account.failedLoginAttempts >= 5) {
                account.failedLoginAttempts = 0;
                account.lockedUntil = LocalDateTime.now(clock).plusMinutes(15);
            }
            accounts.save(account);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email hoặc mật khẩu không đúng");
        }
        account.failedLoginAttempts = 0;
        account.lockedUntil = null;
        account.lastLoginAt = LocalDateTime.now(clock);
        accounts.save(account);
        Authentication authentication = new UsernamePasswordAuthenticationToken(account.email,
                null, List.of(new SimpleGrantedAuthority("ROLE_" + account.role)));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        HttpSession session = request.getSession(true);
        request.changeSessionId();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        return Map.of("email", account.email, "role", account.role, "tenantId", account.tenantId);
    }

    @GetMapping("/me")
    @org.springframework.security.access.prepost.PreAuthorize("permitAll()")
    public Map<String, Object> me(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getName()))
            return Map.of("authenticated", false);
        UserAccount account = accounts.findByEmailIgnoreCase(authentication.getName()).orElseThrow();
        return Map.of("authenticated", true, "email", account.email, "role", account.role, "tenantId", account.tenantId);
    }

    @PostMapping("/logout")
    @org.springframework.security.access.prepost.PreAuthorize("isAuthenticated()")
    public Map<String, String> logout(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) session.invalidate();
        return Map.of("status", "logged_out");
    }

    public record LoginInput(String email, String password) {}
}
