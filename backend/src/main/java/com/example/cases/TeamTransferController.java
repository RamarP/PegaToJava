package com.example.cases;

import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@RestController
@RequestMapping("/api/team-worklist")
public class TeamTransferController {
    private final JdbcTemplate jdbc;
    public TeamTransferController(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    private List<String> team(String manager) {
        return jdbc.queryForList("""
            select distinct u.username from app_users u join app_users m on m.username = ?
            where u.manager_username = m.username or (m.role = 'MUTUAL_FUND_REPRESENTATIVE' and exists
              (select 1 from representative_assistants ra where ra.representative_username = m.username and ra.assistant_username = u.username))
            order by u.username
            """, String.class, manager);
    }
    @GetMapping("/members") public List<String> members(Authentication auth) { return team(auth.getName()); }
    record Transfer(List<Long> caseIds, String targetUsername) {}
    @PostMapping("/transfer") @Transactional
    public Map<String,Object> transfer(@RequestBody Transfer request, Authentication auth) {
        if (request.caseIds() == null || request.caseIds().isEmpty() || request.caseIds().size() > 50 || request.caseIds().contains(null) || new HashSet<>(request.caseIds()).size() != request.caseIds().size())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select between 1 and 50 distinct cases.");
        List<String> team = team(auth.getName());
        if (request.targetUsername() == null || !team.contains(request.targetUsername()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a user in your team.");
        String role = jdbc.queryForObject("select role from app_users where username = ?", String.class, auth.getName());
        List<Long> ids = request.caseIds().stream().sorted().toList();
        for (Long id : ids) {
            var rows = jdbc.queryForList("select assigned_username, status, client_id from cases where id = ? for update", id);
            if (rows.isEmpty() || !team.contains(rows.get(0).get("assigned_username")) || ("MUTUAL_FUND_REPRESENTATIVE".equals(role) && rows.get(0).get("client_id") == null))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A selected case is no longer in your team worklist.");
            if (!Set.of("NEW", "Open-Draft", "Pending Review").contains(rows.get(0).get("status")))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A selected case is finalized and cannot be transferred.");
        }
        jdbc.queryForObject("select set_config('app.audit_actor', ?, true)", String.class, auth.getName());
        for (Long id : ids) jdbc.update("update cases set assigned_username = ? where id = ?", request.targetUsername(), id);
        return Map.of("transferred", ids.size(), "targetUsername", request.targetUsername());
    }
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String,String>> error(ResponseStatusException e) { return ResponseEntity.status(e.getStatusCode()).body(Map.of("error", Objects.requireNonNullElse(e.getReason(), "Invalid request"))); }
}
