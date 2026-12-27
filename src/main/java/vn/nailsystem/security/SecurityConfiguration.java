package vn.nailsystem.security;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.beans.factory.annotation.Value;
import vn.nailsystem.repository.UserAccountRepository;

@Configuration
@EnableMethodSecurity
public class SecurityConfiguration {
    @Value("${app.security.secure-cookies:false}")
    private boolean secureCookies;

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        CookieCsrfTokenRepository csrf = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrf.setCookiePath("/");
        csrf.setCookieCustomizer(cookie -> cookie.sameSite("Strict").secure(secureCookies));
        http
                .csrf(config -> config.csrfTokenRepository(csrf)
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                        .ignoringRequestMatchers("/api/health"))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/", "/index.html", "/app.js", "/i18n.js", "/styles.css", "/favicon.ico",
                                "/api/health", "/api/auth/csrf", "/api/auth/login", "/api/auth/me").permitAll()
                        .requestMatchers("/api/events").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/services", "/api/availability", "/api/branches").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/customers", "/api/appointments", "/api/ai/chat",
                                "/api/public/check-in", "/api/public/time-clock/qr").permitAll()
                        .anyRequest().authenticated())
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session
                        .sessionFixation(fixation -> fixation.changeSessionId())
                        .maximumSessions(1));
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }

    @Bean
    UserDetailsService userDetailsService(UserAccountRepository accounts) {
        return email -> accounts.findByEmailIgnoreCase(email)
                .map(account -> User.withUsername(account.email).password(account.passwordHash)
                        .authorities("ROLE_" + account.role).disabled(!account.enabled).build())
                .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
    }
}
