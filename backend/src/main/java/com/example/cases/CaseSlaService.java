package com.example.cases;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
public class CaseSlaService {
    private final JdbcTemplate jdbc;
    public CaseSlaService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Scheduled(fixedDelayString = "${app.sla.poll-ms:30000}")
    @Transactional
    public void checkInactiveCases() {
        // Lock candidates before checking their latest activity again, so an in-flight update wins.
        List<Long> candidates = jdbc.queryForList("""
            select c.id from cases c where c.status = 'Open-Draft' and c.client_id is not null
              and c.created_at <= clock_timestamp() - interval '5 minutes'
              and not exists (select 1 from case_audit a where a.case_id = c.id
                and a.performed_at > clock_timestamp() - interval '5 minutes')
            order by c.id limit 200 for update skip locked
            """, Long.class);
        if (candidates.isEmpty()) return;
        jdbc.queryForObject("select set_config('app.audit_actor', 'System', true)", String.class);
        for (Long id : candidates) {
            jdbc.update("""
                update cases c set status = 'Pending Review'
                where c.id = ? and c.status = 'Open-Draft'
                  and c.created_at <= clock_timestamp() - interval '5 minutes'
                  and not exists (select 1 from case_audit a where a.case_id = c.id
                    and a.performed_at > clock_timestamp() - interval '5 minutes')
                """, id);
        }
    }
}
