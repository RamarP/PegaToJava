package com.example.cases;

import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/kyc-records")
public class KycImportController {
    private final JdbcTemplate jdbc;
    private final CaseRepository cases;
    public KycImportController(JdbcTemplate jdbc, CaseRepository cases) { this.jdbc = jdbc; this.cases = cases; }
    @GetMapping public Map<String,Object> records(@RequestParam(defaultValue="unassigned") String status, @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size) {
        if (!Set.of("unassigned", "assigned").contains(status) || page < 0 || size < 1 || size > 100 || page > Integer.MAX_VALUE / size) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST);
        String condition = status.equals("assigned") ? "r.case_id is not null" : "r.case_id is null";
        var rows = jdbc.queryForList("select r.id, r.first_name, r.last_name, r.dob, r.imported_at, r.case_id, c.assigned_username from kyc_import_record r left join cases c on c.id = r.case_id where " + condition + " order by r.id desc limit ? offset ?", size, page * size);
        var count = jdbc.queryForObject("select count(*) from kyc_import_record r where " + condition, Long.class);
        return Map.of("content", rows, "totalElements", count, "totalPages", (count + size - 1) / size, "number", page);
    }
    @GetMapping("/assignees") public List<Map<String,Object>> assignees() {
        return jdbc.queryForList("select username, role from app_users where role = 'MUTUAL_FUND_REPRESENTATIVE' order by username");
    }
    record BatchAssignment(List<Long> recordIds, String username) {}
    @PostMapping("/assign") @Transactional
    public ResponseEntity<?> assignBatch(@RequestBody BatchAssignment assignment, Authentication auth) {
        if (assignment.username() == null || assignment.username().isBlank() || assignment.recordIds() == null || assignment.recordIds().isEmpty() || assignment.recordIds().size() > 50 || assignment.recordIds().stream().anyMatch(id -> id == null || id <= 0) || new HashSet<>(assignment.recordIds()).size() != assignment.recordIds().size())
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Select up to 50 different records and an assignee.");
        var users = jdbc.queryForList("select username from app_users where username = ? and role = 'MUTUAL_FUND_REPRESENTATIVE' for share", String.class, assignment.username());
        if (users.isEmpty()) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a Mutual Fund Representative.");
        var records = new ArrayList<Map<String,Object>>();
        for (Long id : assignment.recordIds().stream().sorted().toList()) {
            var rows = jdbc.queryForList("select id, identity_key, first_name, last_name, dob, case_id from kyc_import_record where id = ? for update", id);
            if (rows.isEmpty() || rows.get(0).get("case_id") != null)
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.CONFLICT, "One or more records are no longer available. Refresh and select again.");
            records.add(rows.get(0));
        }
        jdbc.queryForObject("select set_config('app.audit_actor', ?, true)", String.class, auth.getName());
        for (var record : records) {
            var ids = jdbc.queryForList("insert into cases(case_uuid, identity_key, first_name, last_name, dob, created_at, status, assigned_username, original_assigned_username) values (?, ?, ?, ?, ?, now(), 'NEW', ?, ?) on conflict (identity_key) do nothing returning id", Long.class, UUID.randomUUID(), record.get("identity_key"), record.get("first_name"), record.get("last_name"), record.get("dob"), assignment.username(), assignment.username());
            if (ids.isEmpty()) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.CONFLICT, "A case already exists for one of the selected records.");
            jdbc.update("update kyc_import_record set case_id = ?, assigned_by = ?, assigned_at = now() where id = ?", ids.get(0), auth.getName(), record.get("id"));
        }
        return ResponseEntity.ok(Map.of("assigned", records.size()));
    }
    record Assignment(String username) {}
    @PostMapping("/{id}/assign") @Transactional
    public ResponseEntity<?> assign(@PathVariable long id, @RequestBody Assignment assignment, Authentication auth) {
        if (assignment.username() == null || assignment.username().isBlank()) return ResponseEntity.badRequest().body(Map.of("error", "Select an assignee."));
        var users = jdbc.queryForList("select username from app_users where username = ? and role = 'MUTUAL_FUND_REPRESENTATIVE' for share", String.class, assignment.username());
        if (users.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error", "Choose a Mutual Fund Representative."));
        var records = jdbc.queryForList("select identity_key, first_name, last_name, dob, case_id from kyc_import_record where id = ? for update", id);
        if (records.isEmpty()) return ResponseEntity.notFound().build();
        var record = records.get(0);
        if (record.get("case_id") != null) return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "This record has already been assigned."));
        jdbc.queryForObject("select set_config('app.audit_actor', ?, true)", String.class, auth.getName());
        var ids = jdbc.queryForList("insert into cases(case_uuid, identity_key, first_name, last_name, dob, created_at, status, assigned_username, original_assigned_username) values (?, ?, ?, ?, ?, now(), 'NEW', ?, ?) on conflict (identity_key) do nothing returning id", Long.class, UUID.randomUUID(), record.get("identity_key"), record.get("first_name"), record.get("last_name"), record.get("dob"), assignment.username(), assignment.username());
        if (ids.isEmpty()) return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "A case already exists for this record."));
        long caseId = ids.get(0);
        jdbc.update("update kyc_import_record set case_id = ?, assigned_by = ?, assigned_at = now() where id = ?", caseId, auth.getName(), id);
        return ResponseEntity.status(HttpStatus.CREATED).body(cases.findById(caseId).orElseThrow());
    }
}
