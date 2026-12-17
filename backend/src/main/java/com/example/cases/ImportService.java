package com.example.cases;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.*;
import java.util.*;

@Service
public class ImportService {
    private static final Logger log = LoggerFactory.getLogger(ImportService.class);
    private static final int DETAIL_COLUMNS = 161;
    private final CaseRepository repository;
    private final Path path;
    private final DateTimeFormatter dateFormat;
    private final ObjectMapper mapper = new ObjectMapper();
    public ImportService(CaseRepository repository, @Value("${app.csv.path}") String path, @Value("${app.csv.date-format}") String format) {
        this.repository = repository; this.path = Path.of(path); this.dateFormat = DateTimeFormatter.ofPattern(format).withResolverStyle(ResolverStyle.STRICT);
    }
    public record Result(int processed, List<String> errors) {}
    @Scheduled(fixedDelayString="${app.csv.poll-ms}")
    public void scheduledImport() {
        if (!Files.exists(path)) return;
        try { Result result = importFile("System: KYC import"); if (result.processed() > 0 || !result.errors().isEmpty()) log.info("KYC import: {}", result); }
        catch (Exception e) { log.error("KYC import failed: {}", e.getMessage()); }
    }
    public synchronized Result importFile(String actor) throws IOException {
        BasicFileAttributes before = Files.readAttributes(path, BasicFileAttributes.class);
        int processed = 0, lineNumber = 0; List<String> errors = new ArrayList<>();
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String header = reader.readLine(); lineNumber++;
            if (header != null && header.startsWith("\ufeff")) header = header.substring(1);
            if (header == null || !header.split("\\|", -1)[0].equals("H")) throw new IOException("The first line must be an H record.");
            String headerFields = mapper.writeValueAsString(header.split("\\|", -1));
            String line;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                String[] fields = line.split("\\|", -1);
                if (!fields[0].equals("D")) { errors.add("Line " + lineNumber + ": Expected a D record."); continue; }
                if (fields.length != DETAIL_COLUMNS) { errors.add("Line " + lineNumber + ": Expected 161 fields, found " + fields.length + "."); continue; }
                try {
                    String first = fields[2].trim(), last = fields[3].trim();
                    if (first.isEmpty() || last.isEmpty()) throw new IllegalArgumentException("First and last name are required.");
                    if (first.length() > 255 || last.length() > 255) throw new IllegalArgumentException("Names must be at most 255 characters.");
                    LocalDate dob = LocalDate.parse(fields[4].trim(), dateFormat);
                    String identity = "kyc-import\u0000" + Objects.toString(before.fileKey(), path.toAbsolutePath() + ":" + before.creationTime()) + "\u0000" + lineNumber;
                    String key = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8)));
                    if (repository.stageKyc(key, first, last, dob, headerFields, mapper.writeValueAsString(fields)) == 0)
                        errors.add("Line " + lineNumber + ": This row has already been assigned.");
                    else processed++;
                } catch (Exception e) { errors.add("Line " + lineNumber + ": " + e.getMessage()); }
            }
        }
        if (errors.isEmpty()) {
            BasicFileAttributes after = Files.readAttributes(path, BasicFileAttributes.class);
            if (!Objects.equals(before.fileKey(), after.fileKey()) || before.size() != after.size() || !before.lastModifiedTime().equals(after.lastModifiedTime())) {
                errors.add("The file changed during import; it was not moved. Retry once the file is complete.");
            } else {
                Path done = path.toAbsolutePath().getParent().resolve("Done"); Files.createDirectories(done);
                String name = path.getFileName().toString(); int dot = name.lastIndexOf('.');
                String archivedName = (dot > 0 ? name.substring(0, dot) : name) + "-" + UUID.randomUUID() + (dot > 0 ? name.substring(dot) : "");
                Files.move(path, done.resolve(archivedName));
            }
        }
        return new Result(processed, errors);
    }
}
