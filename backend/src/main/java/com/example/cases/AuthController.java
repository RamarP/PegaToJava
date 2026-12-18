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
    record NewUser(String username, String password, String role, String locale, List<String> assistants, String representativeType, List<String> coverage, String email, String mfrCode, String mfrAdviserType, String mfrRegion, String mfrTransit, List<String> mfrRegions, List<String> fpUsernames, String managerType, List<String> managerCoverage, List<String> managerSocTransits, Boolean fpcReviewer, String reviewerType, String bcoWorkPool, String administrativeWorkPool) {}
    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/users") public ResponseEntity<Map<String,String>> createUser(@RequestBody NewUser user, Authentication auth) {
        if (user.username()==null || !user.username().matches("[A-Za-z0-9._-]{3,100}") || user.password()==null || user.password().length()<12 || user.password().length()>72)
            return ResponseEntity.badRequest().body(Map.of("error", "Username must be 3–100 letters, numbers, dots, underscores or hyphens; password must be 12–72 characters."));
        String role = user.role() == null ? "USER" : user.role();
        if (!Set.of("USER", "ADMIN", "REGIONAL_DIRECTOR", "MUTUAL_FUND_REPRESENTATIVE", "ADMIN_ASSISTANT", "COMPLIANCE_OFFICER", "COMPLIANCE_OFFICER_MANAGER", "FINANCIAL_PLANNER", "FINANCIAL_ADVISER", "SEM", "HEAD_OFFICE_USER").contains(role))
            return ResponseEntity.badRequest().body(Map.of("error", "Choose a valid role."));
        String locale = user.locale() == null ? "en-CA" : user.locale();
        if (!Set.of("en-CA", "fr-CA").contains(locale)) return ResponseEntity.badRequest().body(Map.of("error", "Invalid locale."));
        validateReviewer(role, user.fpcReviewer(), user.reviewerType(), user.bcoWorkPool(), user.administrativeWorkPool());
        validateAssistants(role, user.assistants());
        validateFpUsers(role, user.fpUsernames());
        var managerValues = validateManagerCoverage(role, user.managerType(), user.managerCoverage());
        var selectedRegions = validateRegions(user.mfrAdviserType(), user.mfrRegions(), user.mfrRegion());
        validateContactAndMfr(role, user.email(), user.mfrCode(), user.mfrAdviserType(), selectedRegions.isEmpty() ? null : selectedRegions.get(0), user.mfrTransit());
        try { jdbc.update("insert into app_users (username, password_hash, role, locale, email, mfr_code, mfr_adviser_type, mfr_region, mfr_transit) values (?, ?, ?, ?, ?, ?, ?, ?, ?)", user.username(), encoder.encode(user.password()), role, locale, normalized(user.email()), normalized(user.mfrCode()), normalized(user.mfrAdviserType()), selectedRegions.isEmpty() ? null : selectedRegions.get(0), normalized(user.mfrTransit())); }
        catch (DuplicateKeyException e) { return ResponseEntity.status(409).body(Map.of("error", "Username already exists.")); }
        saveReviewer(user.username(), user.fpcReviewer(), user.reviewerType(), user.bcoWorkPool(), user.administrativeWorkPool());
        saveAssistants(user.username(), user.assistants());
        saveMfrRegions(user.username(), selectedRegions);
        saveManagerCoverage(user.username(), role, user.managerType(), managerValues, user.managerSocTransits());
        if ("ADMIN_ASSISTANT".equals(role) && user.fpUsernames() != null) saveAssistantFps(user.username(), user.fpUsernames());
        writeUserAudit(auth.getName(), "CREATE", user.username(), null, userSnapshot(user.username()), false);
        return ResponseEntity.status(201).body(Map.of("message", "User created."));
    }
    @GetMapping("/users") public List<Map<String,Object>> listUsers() {
        var users = jdbc.queryForList("select username, role, locale, manager_username, representative_type, email, mfr_code, mfr_adviser_type, mfr_region, mfr_transit, manager_type, fpc_reviewer, reviewer_type, bco_work_pool, administrative_work_pool from app_users order by username");
        var links = jdbc.queryForList("select representative_username, assistant_username from representative_assistants");
        var coverage = jdbc.queryForList("select username, value from representative_coverage order by value");
        var managerCoverage = jdbc.queryForList("select username, value, receive_soc_case from manager_coverage order by value");
        var mfrRegions = jdbc.queryForList("select username, region from mfr_user_region order by region");
        var fpNames = users.stream().filter(user -> "MUTUAL_FUND_REPRESENTATIVE".equals(user.get("role")) && "FP".equals(user.get("mfr_adviser_type"))).map(user -> user.get("username")).collect(java.util.stream.Collectors.toSet());
        for (var user : users) {
            user.put("fp_usernames", links.stream().filter(link -> link.get("assistant_username").equals(user.get("username")) && fpNames.contains(link.get("representative_username"))).map(link -> link.get("representative_username")).toList());
            user.put("assistants", links.stream().filter(link -> link.get("representative_username").equals(user.get("username"))).map(link -> link.get("assistant_username")).toList());
            user.put("manager_soc_transits", managerCoverage.stream().filter(item -> item.get("username").equals(user.get("username")) && Boolean.TRUE.equals(item.get("receive_soc_case"))).map(item -> item.get("value")).toList());
            user.put("manager_coverage", managerCoverage.stream().filter(item -> item.get("username").equals(user.get("username"))).map(item -> item.get("value")).toList());
            user.put("mfr_regions", mfrRegions.stream().filter(item -> item.get("username").equals(user.get("username"))).map(item -> item.get("region")).toList());
            user.put("coverage", coverage.stream().filter(item -> item.get("username").equals(user.get("username"))).map(item -> item.get("value")).toList());
        }
        return users;
    }
    record UserUpdate(String role, String password, String locale, String managerUsername, List<String> assistants, String representativeType, List<String> coverage, String email, String mfrCode, String mfrAdviserType, String mfrRegion, String mfrTransit, List<String> mfrRegions, List<String> fpUsernames, String managerType, List<String> managerCoverage, List<String> managerSocTransits, Boolean fpcReviewer, String reviewerType, String bcoWorkPool, String administrativeWorkPool) {}
    @org.springframework.transaction.annotation.Transactional
    @PutMapping("/users/{username}") public ResponseEntity<?> updateUser(@PathVariable String username, @RequestBody UserUpdate update, Authentication auth) {
        if (!Set.of("ADMIN", "USER", "REGIONAL_DIRECTOR", "MUTUAL_FUND_REPRESENTATIVE", "ADMIN_ASSISTANT", "COMPLIANCE_OFFICER", "COMPLIANCE_OFFICER_MANAGER", "FINANCIAL_PLANNER", "FINANCIAL_ADVISER", "SEM", "HEAD_OFFICE_USER").contains(update.role() == null ? "" : update.role()))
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
        validateReviewer(update.role(), update.fpcReviewer(), update.reviewerType(), update.bcoWorkPool(), update.administrativeWorkPool());
        validateAssistants(update.role(), update.assistants());
        validateFpUsers(update.role(), update.fpUsernames());
        var managerValues = validateManagerCoverage(update.role(), update.managerType(), update.managerCoverage());
        var selectedRegions = validateRegions(update.mfrAdviserType(), update.mfrRegions(), update.mfrRegion());
        validateContactAndMfr(update.role(), update.email(), update.mfrCode(), update.mfrAdviserType(), selectedRegions.isEmpty() ? null : selectedRegions.get(0), update.mfrTransit());
        var existing = jdbc.queryForList("select username from app_users where username = ? for update", username);
        if (existing.isEmpty()) return ResponseEntity.notFound().build();
        var before = userSnapshot(username);
        String password = update.password();
        if (password != null && !password.isEmpty() && (password.length() < 12 || password.length() > 72 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72))
            return ResponseEntity.badRequest().body(Map.of("error", "Password must be 12–72 characters and at most 72 UTF-8 bytes."));
        int changed = password == null || password.isEmpty()
            ? jdbc.update("update app_users set role = ?, locale = coalesce(?, locale), manager_username = ? where username = ?", update.role(), update.locale(), manager, username)
            : jdbc.update("update app_users set role = ?, password_hash = ?, locale = coalesce(?, locale), manager_username = ? where username = ?", update.role(), encoder.encode(password), update.locale(), manager, username);
        if (changed == 0) return ResponseEntity.notFound().build();
        jdbc.update("update app_users set email = ?, mfr_code = ?, mfr_adviser_type = ?, mfr_region = ?, mfr_transit = ? where username = ?", normalized(update.email()), normalized(update.mfrCode()), normalized(update.mfrAdviserType()), selectedRegions.isEmpty() ? null : selectedRegions.get(0), normalized(update.mfrTransit()), username);
        saveReviewer(username, update.fpcReviewer(), update.reviewerType(), update.bcoWorkPool(), update.administrativeWorkPool());
        saveMfrRegions(username, selectedRegions);
        saveManagerCoverage(username, update.role(), update.managerType(), managerValues, update.managerSocTransits());
        if ("ADMIN_ASSISTANT".equals(update.role()) && update.fpUsernames() != null) saveAssistantFps(username, update.fpUsernames());
        if (update.assistants() != null || !update.role().equals("MUTUAL_FUND_REPRESENTATIVE")) saveAssistants(username, update.assistants());
        writeUserAudit(auth.getName(), "UPDATE", username, before, userSnapshot(username), password != null && !password.isEmpty());
        return ResponseEntity.ok(Map.of("message", "User updated."));
    }
    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<Map<String,String>> invalidRequest(org.springframework.web.server.ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("error", Objects.requireNonNullElse(e.getReason(), "Invalid request")));
    }
    @GetMapping("/users/regions") public List<String> regions() {
        return jdbc.queryForList("select name from mfr_region_catalog order by lower(name), name", String.class);
    }
    record RegionInput(String name) {}
    @PostMapping("/users/regions") public ResponseEntity<?> addRegion(@RequestBody RegionInput input) {
        String name = normalized(input.name());
        if (name == null || name.length() > 100) return ResponseEntity.badRequest().body(Map.of("error", "Enter a region name up to 100 characters."));
        int created = jdbc.update("insert into mfr_region_catalog(name) values (?) on conflict do nothing", name);
        if (created == 0) return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "This region already exists."));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("name", name));
    }
    private static String normalized(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private List<String> validateRegions(String type, List<String> regions, String legacyRegion) {
        var values = regions != null ? regions : legacyRegion == null || legacyRegion.isBlank() ? List.<String>of() : List.of(legacyRegion);
        if (values.size() > 100 || (!"FP".equals(type) && !values.isEmpty()))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Regions apply only to FP (maximum 100).");
        var unique = new HashSet<String>(); var result = new ArrayList<String>();
        for (String value : values) {
            String name = normalized(value);
            if (name == null || name.length() > 100 || !unique.add(name.toLowerCase(Locale.ROOT)))
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Regions must be unique and 1–100 characters.");
            result.add(name);
        }
        return result;
    }
    private void saveMfrRegions(String username, List<String> regions) {
        jdbc.update("delete from mfr_user_region where username = ?", username);
        for (String name : regions) {
            jdbc.update("insert into mfr_region_catalog(name) values (?) on conflict do nothing", name);
            String canonical = jdbc.queryForObject("select name from mfr_region_catalog where lower(name) = lower(?)", String.class, name);
            jdbc.update("insert into mfr_user_region(username, region) values (?, ?)", username, canonical);
        }
    }
    private void validateReviewer(String role, Boolean fpc, String type, String bco, String admin) {
        type = normalized(type); bco = normalized(bco); admin = normalized(admin);
        if (!"COMPLIANCE_OFFICER".equals(role) && (Boolean.TRUE.equals(fpc) || type != null || bco != null || admin != null))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Reviewer details are only available for Compliance Officers.");
        if (type != null && !Set.of("BCO", "ADMIN").contains(type))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid reviewer type.");
        if ((bco != null && bco.length() > 100) || (admin != null && admin.length() > 100))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid work pool.");
    }
    private void saveReviewer(String username, Boolean fpc, String type, String bco, String admin) {
        jdbc.update("update app_users set fpc_reviewer = ?, reviewer_type = ?, bco_work_pool = ?, administrative_work_pool = ? where username = ?", Boolean.TRUE.equals(fpc), normalized(type), normalized(bco), normalized(admin), username);
    }
    private void validateContactAndMfr(String role, String email, String code, String type, String region, String transit) {
        email = normalized(email); code = normalized(code); type = normalized(type); region = normalized(region); transit = normalized(transit);
        if (email != null && (email.length() > 254 || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid email address.");
        if (!role.equals("MUTUAL_FUND_REPRESENTATIVE") && (type != null || region != null || transit != null || (code != null && !role.equals("ADMIN_ASSISTANT"))))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "MFR details are only available for mutual fund representatives.");
        if (role.equals("ADMIN_ASSISTANT") && code == null)
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "MFR code is required for Admin Assistants.");
        if (code != null && code.length() > 100 || region != null && region.length() > 100 || transit != null && transit.length() > 100 || type != null && !Set.of("FP", "FA").contains(type))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid MFR details.");
        if (role.equals("MUTUAL_FUND_REPRESENTATIVE") && !Set.of("FP", "FA").contains(type == null ? "" : type))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Select FP or FA.");
        if ("FP".equals(type) && region == null)
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a valid region.");
        if ("FA".equals(type) && transit == null)
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a transit for FA.");
        if (transit != null && !"FA".equals(type))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "A transit applies only to FA.");
        if (region != null && !"FP".equals(type))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "A region applies only to FP.");
    }
    private List<String> validateManagerCoverage(String role, String type, List<String> coverage) {
        if (!"REGIONAL_DIRECTOR".equals(role) && !"SEM".equals(role) && !"ADMIN_ASSISTANT".equals(role)) {
            if (normalized(type) != null || (coverage != null && !coverage.isEmpty()))
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Manager coverage is only available for Regional Managers/Branch Managers.");
            return List.of();
        }
        if ("REGIONAL_DIRECTOR".equals(role) && !Set.of("RM", "BCO").contains(type == null ? "" : type))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Select RM or BCO.");
        if (("SEM".equals(role) || "ADMIN_ASSISTANT".equals(role)) && normalized(type) != null)
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "This role does not use a manager classification.");
        if ((coverage == null || coverage.isEmpty()) && "ADMIN_ASSISTANT".equals(role)) return List.of();
        if (coverage == null || coverage.isEmpty() || coverage.size() > 100)
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter at least one region or transit.");
        var unique = new HashSet<String>(); var result = new ArrayList<String>();
        for (String item : coverage) {
            String value = normalized(item);
            if (value == null || value.length() > 100 || !unique.add(value.toLowerCase(Locale.ROOT)))
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Coverage values must be unique and 1–100 characters.");
            result.add(value);
        }
        return result;
    }
    private void saveManagerCoverage(String username, String role, String type, List<String> values, List<String> requestedSocTransits) {
        List<String> selected = requestedSocTransits;
        if (selected == null && "BCO".equals(type))
            selected = jdbc.queryForList("select value from manager_coverage where username = ? and receive_soc_case", String.class, username);
        if (selected == null) selected = List.of();
        var allowed = values.stream().map(value -> value.toLowerCase(Locale.ROOT)).collect(java.util.stream.Collectors.toSet());
        var checked = new HashSet<String>();
        for (String raw : selected) {
            String name = normalized(raw);
            if (!"BCO".equals(type) || name == null || !allowed.contains(name.toLowerCase(Locale.ROOT)) || !checked.add(name.toLowerCase(Locale.ROOT)))
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "SOC selections must match unique BCO transits.");
        }
        jdbc.update("update app_users set manager_type = ? where username = ?", normalized(type), username);
        jdbc.update("delete from manager_coverage where username = ?", username);
        for (String value : values) {
            jdbc.update("insert into manager_coverage(username, value, receive_soc_case) values (?, ?, ?)", username, value, checked.contains(value.toLowerCase(Locale.ROOT)));
            if ("RM".equals(type) || "SEM".equals(role) || "ADMIN_ASSISTANT".equals(role)) jdbc.update("insert into mfr_region_catalog(name) values (?) on conflict do nothing", value);
        }
    }
    private void validateFpUsers(String role, List<String> fpUsernames) {
        if (fpUsernames == null || fpUsernames.isEmpty()) return;
        if (!"ADMIN_ASSISTANT".equals(role) || fpUsernames.size() > 100 || fpUsernames.stream().anyMatch(name -> name == null || name.isBlank()) || new HashSet<>(fpUsernames).size() != fpUsernames.size())
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Financial Planner selection.");
        for (String name : fpUsernames) {
            var matches = jdbc.queryForList("select username from app_users where username = ? and role = 'MUTUAL_FUND_REPRESENTATIVE' and mfr_adviser_type = 'FP' for share", String.class, name);
            if (matches.isEmpty()) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Selected Financial Planner is unavailable.");
        }
    }
    private void saveAssistantFps(String assistant, List<String> fpUsernames) {
        jdbc.update("delete from representative_assistants ra using app_users u where ra.assistant_username = ? and ra.representative_username = u.username and u.role = 'MUTUAL_FUND_REPRESENTATIVE' and u.mfr_adviser_type = 'FP'", assistant);
        for (String name : fpUsernames) jdbc.update("insert into representative_assistants(representative_username, assistant_username) values (?, ?) on conflict do nothing", name, assistant);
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
    private Map<String,Object> userSnapshot(String username) {
        var details = new LinkedHashMap<>(jdbc.queryForMap("select username, role, locale, manager_username, email, mfr_code, mfr_adviser_type, mfr_transit, manager_type, fpc_reviewer, reviewer_type, bco_work_pool, administrative_work_pool from app_users where username = ?", username));
        details.put("mfr_regions", jdbc.queryForList("select region from mfr_user_region where username = ? order by region", String.class, username));
        details.put("manager_coverage", jdbc.queryForList("select value, receive_soc_case from manager_coverage where username = ? order by value", username));
        details.put("assistants", jdbc.queryForList("select assistant_username from representative_assistants where representative_username = ? order by assistant_username", String.class, username));
        details.put("representatives", jdbc.queryForList("select representative_username from representative_assistants where assistant_username = ? order by representative_username", String.class, username));
        return details;
    }
    private void writeUserAudit(String actor, String action, String target, Map<String,Object> before, Map<String,Object> after, boolean passwordChanged) {
        var changes = new LinkedHashMap<String,Object>();
        if ("UPDATE".equals(action)) {
            for (String key : after.keySet()) if (!Objects.equals(before.get(key), after.get(key))) {
                var values = new LinkedHashMap<String,Object>(); values.put("before", before.get(key)); values.put("after", after.get(key)); changes.put(key, values);
            }
        } else changes.put("CREATE".equals(action) ? "added" : "removed", "CREATE".equals(action) ? after : before);
        if (passwordChanged) changes.put("password_changed", true);
        try { jdbc.update("insert into user_administration_audit(actor, action, target_username, details) values (?, ?, ?, cast(? as jsonb))", actor, action, target, new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(changes)); }
        catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException("Could not record user audit", e); }
    }
    @GetMapping("/users/audit") public Map<String,Object> userAudit(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size) {
        if (page < 0 || size < 1 || size > 100 || page > Integer.MAX_VALUE / size)
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page or size.");
        var entries = jdbc.query("select id, performed_at, actor, action, target_username, details::text from user_administration_audit order by performed_at desc, id desc limit ? offset ?", (rs, n) -> {
            try { return Map.of("id", rs.getLong(1), "performedAt", rs.getTimestamp(2).toInstant().toString(), "actor", rs.getString(3), "action", rs.getString(4), "targetUsername", rs.getString(5), "details", new com.fasterxml.jackson.databind.ObjectMapper().readTree(rs.getString(6))); }
            catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new java.sql.SQLException("Invalid audit details", e); }
        }, size, page * size);
        long count = Objects.requireNonNull(jdbc.queryForObject("select count(*) from user_administration_audit", Long.class));
        return Map.of("content", entries, "totalElements", count, "totalPages", (count + size - 1) / size, "number", page);
    }
    @org.springframework.transaction.annotation.Transactional
    @DeleteMapping("/users/{username}") public ResponseEntity<?> deleteUser(@PathVariable String username, Authentication auth) {
        if (username.equals(auth.getName())) return ResponseEntity.badRequest().body(Map.of("error", "You cannot delete your own account."));
        var existing = jdbc.queryForList("select username from app_users where username = ? for update", username);
        if (existing.isEmpty()) return ResponseEntity.notFound().build();
        var before = userSnapshot(username);
        try {
            if (jdbc.update("delete from app_users where username = ?", username) == 0) return ResponseEntity.notFound().build();
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            return ResponseEntity.status(409).body(Map.of("error", "User has assigned cases or direct reports. Reassign them before deletion."));
        }
        writeUserAudit(auth.getName(), "DELETE", username, before, null, false);
        return ResponseEntity.ok(Map.of("message", "User deleted."));
    }
}
