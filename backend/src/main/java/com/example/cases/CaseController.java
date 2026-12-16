package com.example.cases;

import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import java.util.*;

@RestController
@RequestMapping("/api")
public class CaseController {
    private final CaseRepository repository;
    private final ImportService importer;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    public CaseController(CaseRepository repository, ImportService importer, org.springframework.jdbc.core.JdbcTemplate jdbc) { this.repository=repository; this.importer=importer; this.jdbc=jdbc; }
    @GetMapping("/cases") public Page<CaseRecord> cases(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size) {
        if (page < 0 || size < 1 || size > 100) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page or size (maximum 100)");
        return repository.findByClientIdIsNull(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
    }
    @GetMapping("/cases/search")
    public Page<CaseRecord> searchCases(@RequestParam String field, @RequestParam String query,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size) {
        if (page < 0 || size < 1 || size > 100 || query == null || query.isBlank() || query.length() > 100)
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid search");
        String value = query.trim();
        if (!Set.of("caseNumber", "clientId", "firstName", "lastName", "status").contains(field))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid search field");
        org.springframework.data.jpa.domain.Specification<CaseRecord> spec = (root, cq, cb) -> {
            if (field.equals("caseNumber")) {
                String number = value.toUpperCase(Locale.ROOT);
                if (!number.matches("(KYC|CBC)-[0-9]+")) return cb.disjunction();
                try {
                    long id = Long.parseLong(number.substring(4));
                    return number.startsWith("KYC-")
                        ? cb.and(cb.equal(root.get("id"), id), cb.isNull(root.get("cbcNumber")))
                        : cb.equal(root.get("cbcNumber"), id);
                } catch (NumberFormatException ex) { return cb.disjunction(); }
            }
            return cb.like(cb.lower(root.get(field)), "%" + value.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%", '!');
        };
        return repository.findAll(spec, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
    }
    @GetMapping("/worklist") public Page<CaseRecord> worklist(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size, org.springframework.security.core.Authentication auth) {
        if (page < 0 || size < 1 || size > 100) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page or size (maximum 100)");
        return repository.findByAssignedUsernameAndClientIdIsNotNull(auth.getName(), PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
    }
    @GetMapping("/team-worklist") public Page<CaseRecord> teamWorklist(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size, org.springframework.security.core.Authentication auth) {
        if (page < 0 || size < 1 || size > 100) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page or size (maximum 100)");
        return repository.findTeamCases(auth.getName(), PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
    }
    @GetMapping("/compliance-workbasket")
    public Page<CaseRecord> complianceWorkbasket(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size, org.springframework.security.core.Authentication auth) {
        if (auth.getAuthorities().stream().noneMatch(a -> Set.of("ROLE_ADMIN", "ROLE_REGIONAL_DIRECTOR", "ROLE_COMPLIANCE_OFFICER_MANAGER").contains(a.getAuthority())))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN);
        if (page < 0 || size < 1 || size > 100) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page or size (maximum 100)");
        return repository.findComplianceWorkbasket(PageRequest.of(page, size));
    }
    @PostMapping("/compliance-workbasket/next")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<CaseRecord> nextComplianceWork(org.springframework.security.core.Authentication auth) {
        if (auth.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_COMPLIANCE_OFFICER")))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN);
        jdbc.queryForObject("select set_config('app.audit_actor', ?, true)", String.class, auth.getName());
        var ids = jdbc.queryForList("""
            with candidate as (select id from cases where workbasket = 'Compliance Approval'
              and status = 'Pending-Deficiency' and client_id is not null order by created_at, id for update skip locked limit 1)
            update cases c set assigned_username = ?, workbasket = null from candidate
            where c.id = candidate.id returning c.id
            """, Long.class, auth.getName());
        return ids.isEmpty() ? ResponseEntity.noContent().build() : ResponseEntity.of(repository.findById(ids.get(0)));
    }
    @PostMapping("/kyc-cases/{id}/assign-to-me")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> assignKycToMe(@PathVariable Long id, org.springframework.security.core.Authentication auth) {
        jdbc.queryForObject("select set_config('app.audit_actor', ?, true)", String.class, auth.getName());
        int changed = jdbc.update("update cases set assigned_username = ? where id = ? and client_id is null and cbc_number is null and assigned_username is null and workbasket is null and status = 'NEW'", auth.getName(), id);
        if (changed == 0) return repository.existsById(id) ? ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "This KYC case is no longer available for assignment.")) : ResponseEntity.notFound().build();
        return ResponseEntity.of(repository.findById(id));
    }
    @GetMapping("/cases/{id}") public ResponseEntity<CaseRecord> caseDetails(@PathVariable Long id) {
        return ResponseEntity.of(repository.findById(id));
    }
    @GetMapping("/cases/{id}/history") public ResponseEntity<?> history(@PathVariable Long id) {
        if (!repository.existsById(id)) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(jdbc.queryForList("select performed_by, performed_at, description from case_audit where case_id = ? order by performed_at desc, id desc limit 200", id));
    }
    record StatusUpdate(String status) {}
    @org.springframework.transaction.annotation.Transactional
    @PatchMapping("/cases/{id}/status") public ResponseEntity<?> updateStatus(@PathVariable Long id, @RequestBody StatusUpdate update, org.springframework.security.core.Authentication auth) {
        if (!Set.of("APPROVED", "UNAPPROVED").contains(update.status() == null ? "" : update.status()))
            return ResponseEntity.badRequest().body(Map.of("error", "Status must be APPROVED or UNAPPROVED."));
        jdbc.queryForObject("select set_config('app.audit_actor', ?, true)", String.class, auth.getName());
        if (repository.updateStatus(id, update.status(), auth.getName()) == 0) {
            if (!repository.existsById(id)) return ResponseEntity.notFound().build();
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "This case is already finalized and cannot be changed."));
        }
        return ResponseEntity.of(repository.findById(id));
    }
    record ReviewDecision(String decision, List<String> returnReasons, String comments) {}
    @GetMapping("/cases/{id}/review") public ResponseEntity<?> getReview(@PathVariable Long id) throws IOException {
        if (!repository.existsById(id)) return ResponseEntity.notFound().build();
        var rows = jdbc.queryForList("select decision, return_reasons::text as reasons, comments, reviewed_by, reviewed_at from case_review where case_id = ?", id);
        if (rows.isEmpty()) return ResponseEntity.noContent().build();
        var row = rows.get(0);
        return ResponseEntity.ok(Map.of("decision", row.get("decision"), "returnReasons", new com.fasterxml.jackson.databind.ObjectMapper().readValue((String)row.get("reasons"), List.class), "comments", row.get("comments"), "reviewedBy", row.get("reviewed_by"), "reviewedAt", row.get("reviewed_at")));
    }
    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/cases/{id}/review") public ResponseEntity<?> submitReview(@PathVariable Long id, @RequestBody ReviewDecision input, org.springframework.security.core.Authentication auth) throws IOException {
        if (!Set.of("APPROVED", "REJECTED").contains(input.decision() == null ? "" : input.decision())) return ResponseEntity.badRequest().body(Map.of("error", "Choose approve or reject."));
        var reasons = input.returnReasons() == null ? List.<String>of() : input.returnReasons();
        if (reasons.size() > 20 || reasons.stream().anyMatch(r -> r == null || r.isBlank() || r.length() > 500)) return ResponseEntity.badRequest().body(Map.of("error", "Enter up to 20 non-empty return reasons (500 characters each)."));
        if (input.decision().equals("REJECTED") && reasons.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error", "At least one return reason is required when rejecting."));
        if (input.decision().equals("APPROVED") && !reasons.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error", "Return reasons apply only to rejection."));
        String comments = input.comments() == null ? "" : input.comments().trim();
        if (comments.length() > 5000) return ResponseEntity.badRequest().body(Map.of("error", "Comments cannot exceed 5000 characters."));
        jdbc.queryForObject("select set_config('app.audit_actor', ?, true)", String.class, auth.getName());
        int updated = input.decision().equals("APPROVED")
            ? jdbc.update("update cases set status = case when client_id is null then 'APPROVED' else 'Pending-Deficiency' end, assigned_username = case when client_id is null then assigned_username else null end, workbasket = case when client_id is null then null else 'Compliance Approval' end where id = ? and status = 'Pending Review' and assigned_username = ?", id, auth.getName())
            : jdbc.update("update cases set status = case when client_id is null then 'REJECTED' else 'Open-Need Info' end, assigned_username = case when client_id is null then assigned_username else original_assigned_username end, workbasket = null where id = ? and status = 'Pending Review' and (client_id is null or exists (select 1 from app_users u where u.username = original_assigned_username)) and assigned_username = ?", id, auth.getName());
        if (updated == 0) return repository.existsById(id) ? ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "The case is no longer pending review or its original assignee is unavailable.")) : ResponseEntity.notFound().build();
        jdbc.update("insert into case_review(case_id, decision, return_reasons, comments, reviewed_by) values (?, ?, cast(? as jsonb), ?, ?)", id, input.decision(), new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(reasons.stream().map(String::trim).toList()), comments, auth.getName());
        return ResponseEntity.of(repository.findById(id));
    }
    record ComplianceDecision(String decision, String comments) {}
    @PostMapping("/cases/{id}/compliance-decision")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> complianceDecision(@PathVariable Long id, @RequestBody ComplianceDecision input, org.springframework.security.core.Authentication auth) {
        if (auth.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_COMPLIANCE_OFFICER")))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN);
        if (!Set.of("APPROVED", "REJECTED").contains(input.decision() == null ? "" : input.decision()))
            return ResponseEntity.badRequest().body(Map.of("error", "Choose approve or reject."));
        String comments = input.comments() == null ? "" : input.comments().trim();
        if (comments.length() > 5000) return ResponseEntity.badRequest().body(Map.of("error", "Comments cannot exceed 5000 characters."));
        jdbc.queryForObject("select set_config('app.audit_actor', ?, true)", String.class, auth.getName());
        int changed = jdbc.update("update cases set status = 'Resolved-Completed', assigned_username = null, workbasket = null where id = ? and client_id is not null and status = 'Pending-Deficiency' and assigned_username = ?", id, auth.getName());
        if (changed == 0) return repository.existsById(id) ? ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "This case is no longer awaiting compliance review.")) : ResponseEntity.notFound().build();
        jdbc.update("insert into compliance_decision(case_id, decision, comments, decided_by) values (?, ?, ?, ?)", id, input.decision(), comments, auth.getName());
        return ResponseEntity.of(repository.findById(id));
    }
    @GetMapping("/cases/{id}/compliance-decision")
    public ResponseEntity<?> getComplianceDecision(@PathVariable Long id) {
        var rows = jdbc.queryForList("select decision, comments, decided_by, decided_at from compliance_decision where case_id = ?", id);
        return rows.isEmpty() ? ResponseEntity.noContent().build() : ResponseEntity.ok(rows.get(0));
    }
    @PostMapping("/imports") public ImportService.Result importCsv(org.springframework.security.core.Authentication auth) throws IOException { return importer.importFile(auth.getName()); }
    @ExceptionHandler(IOException.class) public ResponseEntity<Map<String,String>> ioError(IOException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", "Could not read CSV: " + e.getMessage()));
    }
}
