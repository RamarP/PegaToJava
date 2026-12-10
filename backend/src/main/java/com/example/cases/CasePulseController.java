package com.example.cases;

import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/cases/{caseId}/pulse")
public class CasePulseController {
    private final JdbcTemplate jdbc;
    public CasePulseController(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    record NoteInput(String note) {}

    @GetMapping public ResponseEntity<?> list(@PathVariable long caseId) {
        if (jdbc.queryForObject("select count(*) from cases where id = ?", Integer.class, caseId) == 0) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(jdbc.queryForList("select id, note, author, created_at from case_pulse_note where case_id = ? order by created_at desc, id desc", caseId));
    }
    @PostMapping @Transactional public ResponseEntity<?> add(@PathVariable long caseId, @RequestBody NoteInput input, Authentication auth) {
        String note = input.note() == null ? "" : input.note().trim();
        if (note.isEmpty() || note.length() > 5000) return ResponseEntity.badRequest().body(Map.of("error", "Enter a note of 1–5000 characters."));
        var statuses = jdbc.query("select status from cases where id = ? and assigned_username = ? for update", (rs, row) -> rs.getString(1), caseId, auth.getName());
        if (statuses.isEmpty()) return ResponseEntity.notFound().build();
        if (Set.of("APPROVED", "UNAPPROVED", "REJECTED", "Resolved-Completed").contains(statuses.get(0)))
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Notes cannot be added to a finalized case."));
        var rows = jdbc.queryForList("insert into case_pulse_note(case_id, note, author) values (?, ?, ?) returning id, note, author, created_at", caseId, note, auth.getName());
        jdbc.update("insert into case_audit(case_id, performed_by, description) values (?, ?, 'Pulse note added')", caseId, auth.getName());
        return ResponseEntity.status(HttpStatus.CREATED).body(rows.get(0));
    }
}
