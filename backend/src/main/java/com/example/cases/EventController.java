package com.example.cases;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@RestController
public class EventController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    public EventController(JdbcTemplate jdbc, ObjectMapper mapper) { this.jdbc=jdbc; this.mapper=mapper; }
    @PostMapping("/api/events/cases")
    @Transactional
    public ResponseEntity<Map<String,Object>> receive(@RequestBody JsonNode event) throws Exception {
        String clientId = required(event.path("client"), "client_id", 100);
        String first = required(event.path("client"), "first_name", 255);
        String last = required(event.path("client"), "last_name", 255);
        String assigned = required(event, "assigned_username", 100);
        var users = jdbc.query("select username from app_users where username = ? for key share", (rs, n) -> rs.getString(1), assigned);
        if (users.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Assigned user does not exist");
        String identity = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(("event-client:" + clientId).getBytes(StandardCharsets.UTF_8)));
        jdbc.queryForObject("select set_config('app.audit_actor', 'System: API event', true)", String.class);
        var results = jdbc.queryForList("""
            insert into cases (case_uuid, identity_key, client_id, first_name, last_name, dob, created_at, status, assigned_username, original_assigned_username, event_payload, cbc_number)
            values (?, ?, ?, ?, ?, null, now(), 'Open-Draft', ?, ?, cast(? as jsonb), nextval('cbc_case_number_seq'))
            on conflict (identity_key) do update set first_name = excluded.first_name, last_name = excluded.last_name,
                assigned_username = excluded.assigned_username, event_payload = excluded.event_payload
            where cases.status in ('NEW', 'Open-Draft', 'Pending Review', 'Open-Need Info')
            returning case_uuid, client_id, assigned_username, status, 'CBC-' || cbc_number as case_number
            """, UUID.randomUUID(), identity, clientId, first, last, assigned, assigned, mapper.writeValueAsString(event));
        if (results.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "This case is already finalized and cannot be changed.");
        return ResponseEntity.ok(results.get(0));
    }
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String,String>> validationError(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("error", Objects.requireNonNullElse(e.getReason(), "Invalid request")));
    }
    private static String required(JsonNode parent, String name, int max) {
        JsonNode value=parent.path(name);
        if (!value.isTextual() || value.asText().isBlank() || value.asText().length()>max)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing or invalid " + name);
        return value.asText().trim();
    }
}
