package com.example.cases;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.boot.ApplicationRunner;

@Configuration
public class SecurityConfig {
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
    @Bean UserDetailsService users(JdbcTemplate jdbc) {
        return username -> jdbc.query("select username, password_hash, role from app_users where username = ?", rs -> {
            if (!rs.next()) throw new UsernameNotFoundException("User not found");
            return User.withUsername(rs.getString(1)).password(rs.getString(2)).roles(rs.getString(3)).build();
        }, username);
    }
    @Bean ApplicationRunner initializeUsers(JdbcTemplate jdbc, PasswordEncoder encoder,
            @Value("${APP_ADMIN_USER:}") String username, @Value("${APP_ADMIN_PASSWORD:}") String password) {
        return args -> {
            jdbc.execute("create table if not exists app_users (username varchar(100) primary key, password_hash varchar(100) not null, role varchar(40) not null, locale varchar(10) not null default 'en-CA', manager_username varchar(100) references app_users(username))");
            jdbc.execute("create table if not exists representative_assistants (representative_username varchar(100) not null references app_users(username) on delete cascade, assistant_username varchar(100) not null references app_users(username) on delete cascade, primary key (representative_username, assistant_username))");
            if (!username.isBlank() && !password.isBlank()) {
                jdbc.update("insert into app_users (username, password_hash, role) values (?, ?, 'ADMIN') on conflict (username) do nothing", username, encoder.encode(password));
            }
        };
    }
    @Bean @org.springframework.core.annotation.Order(1)
    SecurityFilterChain eventSecurity(HttpSecurity http, @Value("${EVENT_API_KEY:}") String apiKey) throws Exception {
        var keyFilter = new org.springframework.web.filter.OncePerRequestFilter() {
            @Override protected void doFilterInternal(jakarta.servlet.http.HttpServletRequest req, jakarta.servlet.http.HttpServletResponse res, jakarta.servlet.FilterChain chain) throws jakarta.servlet.ServletException, java.io.IOException {
                String supplied = req.getHeader("X-API-Key");
                if (apiKey.isBlank() || supplied == null || !java.security.MessageDigest.isEqual(apiKey.getBytes(java.nio.charset.StandardCharsets.UTF_8), supplied.getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
                    res.sendError(401); return;
                }
                chain.doFilter(req, res);
            }
        };
        return http.securityMatcher("/api/events/cases").csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
            .addFilterBefore(keyFilter, org.springframework.security.web.authentication.AnonymousAuthenticationFilter.class)
            .authorizeHttpRequests(auth -> auth.anyRequest().permitAll()).build();
    }
    @Bean @org.springframework.core.annotation.Order(2) SecurityFilterChain security(HttpSecurity http, JdbcTemplate jdbc) throws Exception {
        var refreshAccount = new org.springframework.web.filter.OncePerRequestFilter() {
            @Override protected void doFilterInternal(jakarta.servlet.http.HttpServletRequest req, jakarta.servlet.http.HttpServletResponse res, jakarta.servlet.FilterChain chain) throws jakarta.servlet.ServletException, java.io.IOException {
                var context = org.springframework.security.core.context.SecurityContextHolder.getContext();
                var auth = context.getAuthentication();
                if (auth != null && auth.isAuthenticated() && !(auth instanceof org.springframework.security.authentication.AnonymousAuthenticationToken)) {
                    var roles = jdbc.query("select role from app_users where username = ?", (rs, row) -> rs.getString(1), auth.getName());
                    if (roles.isEmpty()) {
                        if (req.getSession(false) != null) req.getSession(false).invalidate();
                        org.springframework.security.core.context.SecurityContextHolder.clearContext();
                    } else {
                        var refreshed = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(auth.getPrincipal(), auth.getCredentials(), java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + roles.get(0))));
                        context.setAuthentication(refreshed);
                    }
                }
                chain.doFilter(req, res);
            }
        };
        return http.addFilterAfter(refreshAccount, org.springframework.security.web.context.SecurityContextHolderFilter.class).authorizeHttpRequests(auth -> auth.requestMatchers("/api/csrf", "/api/login").permitAll()
                .requestMatchers("/api/users/**").hasRole("ADMIN").requestMatchers("/api/kyc-records", "/api/kyc-records/**").hasAnyRole("REGIONAL_DIRECTOR", "ADMIN").anyRequest().authenticated())
            .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
            .formLogin(form -> form.loginProcessingUrl("/api/login")
                .successHandler((req, res, auth) -> res.setStatus(204))
                .failureHandler((req, res, ex) -> res.setStatus(401)).permitAll())
            .logout(logout -> logout.logoutUrl("/api/logout").logoutSuccessHandler((req, res, auth) -> res.setStatus(204)))
            .build();
    }
}
