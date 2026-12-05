package hms;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class HmsSecurity {
    @Bean
    PasswordEncoder passwords() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    UserDetailsService users(Workspace workspace) {
        return email -> {
            var account = workspace.account(normalize(email));
            return User.withUsername(account.email()).password(account.hash())
                .roles(account.role().name()).disabled(!account.enabled()).build();
        };
    }

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    SecurityFilterChain webSecurity(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/login", "/style.css", "/actuator/health").permitAll()
                .anyRequest().authenticated())
            .formLogin(login -> login.loginPage("/login").usernameParameter("email").defaultSuccessUrl("/", true))
            .logout(logout -> logout.logoutSuccessUrl("/login?logout"))
            .headers(headers -> headers.contentSecurityPolicy(csp -> csp
                .policyDirectives("default-src 'self'; frame-ancestors 'none'; form-action 'self'")))
            .build();
    }

    @Bean
    ApplicationRunner bootstrap(JdbcTemplate db, PasswordEncoder passwords, Environment env) {
        return args -> {
            Long admins = db.queryForObject("select count(*) from accounts where role = 'SUPER_ADMIN'", Long.class);
            if (admins == null || admins == 0) {
                String email = normalize(env.getProperty("HMS_SUPER_EMAIL", "superadmin@hms.local"));
                String password = env.getProperty("HMS_SUPER_PASSWORD", "");
                validateEmail(email);
                validatePassword(password);
                db.update("""
                    insert into accounts (email, full_name, password_hash, role)
                    values (?, 'System administrator', ?, 'SUPER_ADMIN') on conflict (email) do nothing
                    """, email, passwords.encode(password));
            }
        };
    }

    static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    static void validateEmail(String email) {
        if (email.length() > 254 || !email.matches("[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+")) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }
    }

    static void validatePassword(String password) {
        if (password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Passwords must be at least 12 characters and at most 72 UTF-8 bytes.");
        }
    }
}
