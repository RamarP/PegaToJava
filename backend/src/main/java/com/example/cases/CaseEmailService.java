package com.example.cases;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = "app.case-email.enabled", havingValue = "true")
public class CaseEmailService {
    private static final Logger log = LoggerFactory.getLogger(CaseEmailService.class);
    private final JdbcTemplate jdbc;
    private final JavaMailSender mail;
    private final String recipient;
    private final String sender;

    public CaseEmailService(JdbcTemplate jdbc, JavaMailSender mail,
            @Value("${app.case-email.to}") String recipient, @Value("${app.case-email.from}") String sender) {
        if (recipient.isBlank() || sender.isBlank()) throw new IllegalArgumentException("Case email sender and recipient are required");
        this.jdbc = jdbc; this.mail = mail; this.recipient = recipient; this.sender = sender;
    }
    @Scheduled(fixedDelayString = "${app.case-email.poll-ms:30000}")
    @Transactional
    public void sendPending() {
        var pending = jdbc.query("select case_id, case_number from case_email_outbox where sent_at is null order by created_at, case_id limit 1 for update skip locked",
                (rs, row) -> new Pending(rs.getLong(1), rs.getString(2)));
        if (pending.isEmpty()) return;
        Pending item = pending.get(0);
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(sender); message.setTo(recipient);
        message.setSubject("New case created: " + item.caseNumber());
        message.setText("A new case has been created.\nCase number: " + item.caseNumber());
        try { mail.send(message); }
        catch (Exception e) { log.warn("Could not send creation notification for case {}; will retry", item.caseNumber(), e); return; }
        jdbc.update("update case_email_outbox set sent_at = clock_timestamp() where case_id = ?", item.caseId());
    }
    private record Pending(long caseId, String caseNumber) {}
}
