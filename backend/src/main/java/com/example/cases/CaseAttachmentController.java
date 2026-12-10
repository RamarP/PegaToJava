package com.example.cases;

import org.springframework.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

@RestController
@RequestMapping("/api/cases/{caseId}/attachments")
public class CaseAttachmentController {
    private static final long MAX_SIZE = 10 * 1024 * 1024;
    private final JdbcTemplate jdbc;
    private final Path directory;
    private final AttachmentMalwareScanner scanner;
    public CaseAttachmentController(JdbcTemplate jdbc, AttachmentMalwareScanner scanner, @Value("${app.attachments.directory}") String directory) { this.jdbc = jdbc; this.scanner = scanner; this.directory = Path.of(directory); }

    @GetMapping public ResponseEntity<?> list(@PathVariable long caseId) {
        if (jdbc.queryForObject("select count(*) from cases where id = ?", Integer.class, caseId) == 0) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(jdbc.queryForList("select id, filename, size_bytes, uploaded_by, uploaded_at from case_attachments where case_id = ? order by id", caseId));
    }
    @PostMapping @Transactional
    public ResponseEntity<?> upload(@PathVariable long caseId, @RequestParam("file") MultipartFile file, Authentication auth) throws IOException {
        var statuses = jdbc.query("select status from cases where id = ? and assigned_username = ? for update", (rs, n) -> rs.getString(1), caseId, auth.getName());
        if (statuses.isEmpty()) return ResponseEntity.notFound().build();
        if (Set.of("APPROVED", "UNAPPROVED", "REJECTED", "Resolved-Completed").contains(statuses.get(0)))
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Attachments cannot be added to a finalized case."));
        String name = Objects.requireNonNullElse(file.getOriginalFilename(), "").replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "").trim();
        if (name.isEmpty() || name.length() > 255 || file.isEmpty() || file.getSize() > MAX_SIZE)
            return ResponseEntity.badRequest().body(Map.of("error", "Choose a non-empty file up to 10 MB with a filename of at most 255 characters."));
        byte[] content = file.getBytes();
        try {
            if (!scanner.isClean(content)) return ResponseEntity.unprocessableEntity().body(Map.of("error", "The file was rejected because malware was detected."));
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "Attachment scanning is unavailable. Please try again later."));
        }
        Files.createDirectories(directory);
        UUID storageKey = UUID.randomUUID();
        Path storedFile = directory.resolve(storageKey + ".base64");
        Files.writeString(storedFile, Base64.getEncoder().encodeToString(content), StandardCharsets.US_ASCII, StandardOpenOption.CREATE_NEW);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) try { Files.deleteIfExists(storedFile); } catch (IOException ignored) { }
            }
        });
        jdbc.update("insert into case_attachments(case_id, filename, storage_key, size_bytes, uploaded_by) values (?, ?, ?, ?, ?)", caseId, name, storageKey, file.getSize(), auth.getName());
        jdbc.update("insert into case_audit(case_id, performed_by, description) values (?, ?, ?)", caseId, auth.getName(), "Attachment added: " + name);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("message", "Attachment added."));
    }
    @GetMapping("/{attachmentId}") public ResponseEntity<byte[]> download(@PathVariable long caseId, @PathVariable long attachmentId) throws IOException {
        var rows = jdbc.query("select filename, content, storage_key from case_attachments where case_id = ? and id = ?", (rs, n) -> new Attachment(rs.getString(1), rs.getBytes(2), rs.getObject(3, UUID.class)), caseId, attachmentId);
        if (rows.isEmpty()) return ResponseEntity.notFound().build();
        var attachment = rows.get(0);
        byte[] bytes = attachment.storageKey() == null ? attachment.content() : Base64.getDecoder().decode(Files.readString(directory.resolve(attachment.storageKey() + ".base64"), StandardCharsets.US_ASCII));
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(attachment.name(), StandardCharsets.UTF_8).build().toString())
            .header("X-Content-Type-Options", "nosniff").body(bytes);
    }
    private record Attachment(String name, byte[] content, UUID storageKey) {}
}
