package com.example.cases;

import org.apache.commons.csv.*;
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
import java.text.Normalizer;
import java.time.*;
import java.time.format.*;
import java.util.*;

@Service
public class ImportService {
    private static final Logger log=LoggerFactory.getLogger(ImportService.class);
    private final CaseRepository repository;
    private final Path path;
    private final DateTimeFormatter dateFormat;
    public ImportService(CaseRepository repository, @Value("${app.csv.path}") String path, @Value("${app.csv.date-format}") String format) {
        this.repository=repository; this.path=Path.of(path); this.dateFormat=DateTimeFormatter.ofPattern(format).withResolverStyle(ResolverStyle.STRICT);
    }
    public record Result(int processed, List<String> errors) {}
    @Scheduled(fixedDelayString="${app.csv.poll-ms}")
    public void scheduledImport() {
        if (!Files.exists(path)) return;
        try { Result result=importFile("System: CSV import"); if (result.processed()>0 || !result.errors().isEmpty()) log.info("CSV import: {}", result); }
        catch (Exception e) { log.error("CSV import failed: {}", e.getMessage()); }
    }
    public synchronized Result importFile(String actor) throws IOException {
        BasicFileAttributes before = Files.readAttributes(path, BasicFileAttributes.class);
        int processed=0; List<String> errors=new ArrayList<>();
        try (BufferedReader reader=Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            reader.mark(1); if (reader.read() != '\ufeff') reader.reset();
            CSVFormat format=CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).setIgnoreEmptyLines(true).get();
            try (CSVParser parser=format.parse(reader)) {
                for (String header : List.of("FirstName", "LastName", "DOB"))
                    if (!parser.getHeaderMap().containsKey(header)) throw new IOException("Missing CSV column: " + header);
                for (CSVRecord row : parser) {
                    try {
                        String first=row.get("FirstName").trim(), last=row.get("LastName").trim();
                        if (first.isEmpty() || last.isEmpty()) throw new IllegalArgumentException("FirstName and LastName are required");
                        if (first.length()>255 || last.length()>255) throw new IllegalArgumentException("Names must be at most 255 characters");
                        LocalDate dob=LocalDate.parse(row.get("DOB").trim(), dateFormat);
                        String identity=normalize(first)+"\u0000"+normalize(last)+"\u0000"+dob;
                        String key=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8)));
                        if (repository.upsert(UUID.randomUUID(), key, first, last, dob, Instant.now(), actor) == 0)
                            errors.add("Record " + row.getRecordNumber() + ": Case is finalized and cannot be changed.");
                        else processed++;
                    } catch (Exception e) { errors.add("Record " + row.getRecordNumber() + ": " + e.getMessage()); }
                }
            }
        }
        if (errors.isEmpty()) {
            BasicFileAttributes after = Files.readAttributes(path, BasicFileAttributes.class);
            if (!Objects.equals(before.fileKey(), after.fileKey()) || before.size() != after.size() || !before.lastModifiedTime().equals(after.lastModifiedTime())) {
                errors.add("The file changed during import; it was not moved. Retry once the file is complete.");
            } else {
                Path done = path.toAbsolutePath().getParent().resolve("Done");
                Files.createDirectories(done);
                String name = path.getFileName().toString();
                int dot = name.lastIndexOf('.');
                String archivedName = (dot > 0 ? name.substring(0, dot) : name) + "-" + UUID.randomUUID() + (dot > 0 ? name.substring(dot) : "");
                Files.move(path, done.resolve(archivedName));
            }
        }
        return new Result(processed, errors);
    }
    private static String normalize(String value) { return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT); }
}
