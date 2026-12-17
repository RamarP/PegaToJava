package com.example.cases;

import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.dao.DuplicateKeyException;
import java.util.*;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    public AuthController(JdbcTemplate jdbc, PasswordEncoder encoder) { this.jdbc=jdbc; this.encoder=encoder; }
    @GetMapping("/csrf") public Map<String,String> csrf(CsrfToken token) { return Map.of("token",token.getToken(), "headerName",token.getHeaderName()); }
    @GetMapping("/me") public Map<String,Object> me(Authentication auth) {
        return Map.of("username",auth.getName(), "admin",auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN")), "locale", jdbc.queryForObject("select locale from app_users where username = ?", String.class, auth.getName()), "role", jdbc.queryForObject("select role from app_users where username = ?", String.class, auth.getName()));
    }
    record NewUser(String username, String password, String role, String locale, List<String> assistants, String representativeType, List<String> coverage) {}
    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/users") public ResponseEntity<Map<String,String>> createUser(@RequestBody NewUser user) {
        if (user.username()==null || !user.username().matches("[A-Za-z0-9._-]{3,100}") || user.password()==null || user.password().length()<12 || user.password().length()>72)
            return ResponseEntity.badRequest().body(Map.of("error", "Username must be 3–100 letters, numbers, dots, underscores or hyphens; password must be 12–72 characters."));
        String role = user.role() == null ? "USER" : user.role();
        if (!Set.of("USER", "ADMIN", "REGIONAL_DIRECTOR", "MUTUAL_FUND_REPRESENTATIVE", "ADMIN_ASSISTANT", "COMPLIANCE_OFFICER", "COMPLIANCE_OFFICER_MANAGER", "FINANCIAL_PLANNER", "FINANCIAL_ADVISER").contains(role))
            return ResponseEntity.badRequest().body(Map.of("error", "Choose a valid role."));
        String locale = user.locale() == null ? "en-CA" : user.locale();
        if (!Set.of("en-CA", "fr-CA").contains(locale)) return ResponseEntity.badRequest().body(Map.of("error", "Invalid locale."));
        validateAssistants(role, user.assistants());
        validateCoverage(role, user.representativeType(), user.coverage());
        try { jdbc.update("insert into app_users (username, password_hash, role, locale) values (?, ?, ?, ?)", user.username(), encoder.encode(user.password()), role, locale); }
        catch (DuplicateKeyException e) { return ResponseEntity.status(409).body(Map.of("error", "Username already exists.")); }
        saveAssistants(user.username(), user.assistants());
        saveCoverage(user.username(), role, user.representativeType(), user.coverage());
        return ResponseEntity.status(201).body(Map.of("message", "User created."));
    }
    @GetMapping("/users") public List<Map<String,Object>> listUsers() {
        var users = jdbc.queryForList("select username, role, locale, manager_username, representative_type from app_users order by username");
        var links = jdbc.queryForList("select representative_username, assistant_username from representative_assistants");
        var coverage = jdbc.queryForList("select username, value from representative_coverage order by value");
        for (var user : users) {
            user.put("assistants", links.stream().filter(link -> link.get("representative_username").equals(user.get("username"))).map(link -> link.get("assistant_username")).toList());
            user.put("coverage", coverage.stream().filter(item -> item.get("username").equals(user.get("username"))).map(item -> item.get("value")).toList());
        }
        return users;
    }
    record UserUpdate(String role, String password, String locale, String managerUsername, List<String> assistants, String representativeType, List<String> coverage) {}
    @org.springframework.transaction.annotation.Transactional
    @PutMapping("/users/{username}") public ResponseEntity<?> updateUser(@PathVariable String username, @RequestBody UserUpdate update, Authentication auth) {
        if (!Set.of("ADMIN", "USER", "REGIONAL_DIRECTOR", "MUTUAL_FUND_REPRESENTATIVE", "ADMIN_ASSISTANT", "COMPLIANCE_OFFICER", "COMPLIANCE_OFFICER_MANAGER", "FINANCIAL_PLANNER", "FINANCIAL_ADVISER").contains(update.role() == null ? "" : update.role()))
            return ResponseEntity.badRequest().body(Map.of("error", "Choose a valid role."));
        if (username.equals(auth.getName()) && !update.role().equals("ADMIN"))
            return ResponseEntity.badRequest().body(Map.of("error", "You cannot remove your own administrator access."));
        if (update.locale() != null && !Set.of("en-CA", "fr-CA").contains(update.locale())) return ResponseEntity.badRequest().body(Map.of("error", "Invalid locale."));
        String manager = update.managerUsername();
        if (manager != null && manager.isBlank()) manager = null;
        if (username.equals(manager)) return ResponseEntity.badRequest().body(Map.of("error", "A user cannot report to themselves."));
        if (manager != null && jdbc.queryForObject("select count(*) from app_users where username = ?", Integer.class, manager) == 0)
            return ResponseEntity.badRequest().body(Map.of("error", "Reporting manager does not exist."));
        if (!update.role().equals("ADMIN_ASSISTANT") && jdbc.queryForObject("select count(*) from representative_assistants where assistant_username = ?", Integer.class, username) > 0)
            return ResponseEntity.status(409).body(Map.of("error", "Remove this assistant from representatives before changing their role."));
        validateAssistants(update.role(), update.assistants());
        validateCoverage(update.role(), update.representativeType(), update.coverage());
        String password = update.password();
        if (password != null && !password.isEmpty() && (password.length() < 12 || password.length() > 72 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72))
            return ResponseEntity.badRequest().body(Map.of("error", "Password must be 12–72 characters and at most 72 UTF-8 bytes."));
        int changed = password == null || password.isEmpty()
            ? jdbc.update("update app_users set role = ?, locale = coalesce(?, locale), manager_username = ? where username = ?", update.role(), update.locale(), manager, username)
            : jdbc.update("update app_users set role = ?, password_hash = ?, locale = coalesce(?, locale), manager_username = ? where username = ?", update.role(), encoder.encode(password), update.locale(), manager, username);
        if (changed == 0) return ResponseEntity.notFound().build();
        if (update.assistants() != null || !update.role().equals("MUTUAL_FUND_REPRESENTATIVE")) saveAssistants(username, update.assistants());
        saveCoverage(username, update.role(), update.representativeType(), update.coverage());
        return ResponseEntity.ok(Map.of("message", "User updated."));
    }
    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<Map<String,String>> invalidRequest(org.springframework.web.server.ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("error", Objects.requireNonNullElse(e.getReason(), "Invalid request")));
    }
    private void validateCoverage(String role, String type, List<String> values) {
        if (!role.equals("MUTUAL_FUND_REPRESENTATIVE")) {
            if (type != null || (values != null && !values.isEmpty()))
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Coverage is only available for mutual fund representatives.");
            return;
        }
        if (!Set.of("RD", "BCO").contains(type == null ? "" : type) || values == null || values.isEmpty() || values.size() > 100)
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Select RD or BCO and add at least one region or transit.");
        var unique = new HashSet<String>();
        for (String value : values) {
            if (value == null || value.isBlank() || value.trim().length() > 100 || !unique.add(value.trim().toLowerCase(Locale.ROOT)))
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Coverage values must be unique and 1–100 characters.");
        }
    }
    private void saveCoverage(String username, String role, String type, List<String> values) {
        jdbc.update("update app_users set representative_type = ? where username = ?", role.equals("MUTUAL_FUND_REPRESENTATIVE") ? type : null, username);
        jdbc.update("delete from representative_coverage where username = ?", username);
        if (values != null) for (String value : values)
            jdbc.update("insert into representative_coverage(username, value) values (?, ?)", username, value.trim());
    }
    private void validateAssistants(String role, List<String> assistants) {
        if (assistants == null || assistants.isEmpty()) return;
        if (!role.equals("MUTUAL_FUND_REPRESENTATIVE") || new HashSet<>(assistants).size() != assistants.size())
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid assistant selection.");
        for (String assistant : assistants) {
            if (assistant == null || jdbc.queryForObject("select count(*) from app_users where username = ? and role = 'ADMIN_ASSISTANT'", Integer.class, assistant) != 1)
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Selected assistant does not exist or has another role.");
        }
    }
    private void saveAssistants(String representative, List<String> assistants) {
        jdbc.update("delete from representative_assistants where representative_username = ?", representative);
        if (assistants != null) for (String assistant : assistants)
            jdbc.update("insert into representative_assistants (representative_username, assistant_username) values (?, ?)", representative, assistant);
    }
    @DeleteMapping("/users/{username}") public ResponseEntity<?> deleteUser(@PathVariable String username, Authentication auth) {
        if (username.equals(auth.getName())) return ResponseEntity.badRequest().body(Map.of("error", "You cannot delete your own account."));
        try {
            if (jdbc.update("delete from app_users where username = ?", username) == 0) return ResponseEntity.notFound().build();
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            return ResponseEntity.status(409).body(Map.of("error", "User has assigned cases or direct reports. Reassign them before deletion."));
        }
        return ResponseEntity.ok(Map.of("message", "User deleted."));
    }
}
