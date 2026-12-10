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
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the assigned user can change a case; team transfers are unavailable.");
    }
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String,String>> error(ResponseStatusException e) { return ResponseEntity.status(e.getStatusCode()).body(Map.of("error", Objects.requireNonNullElse(e.getReason(), "Invalid request"))); }
}
