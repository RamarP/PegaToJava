package com.example.cases;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.FileAlreadyExistsException;
import java.time.LocalDate;
import java.time.ZoneId;

@Service
public class DailyCaseExportService {
    private static final Logger log = LoggerFactory.getLogger(DailyCaseExportService.class);
    private final CaseRepository cases;
    private final String directory;
    private final ZoneId zone;

    public DailyCaseExportService(CaseRepository cases, @Value("${app.export.directory:}") String directory,
                                  @Value("${app.export.zone:America/Toronto}") String zone) {
        this.cases = cases;
        this.directory = directory;
        this.zone = ZoneId.of(zone);
    }

    @Scheduled(cron = "${app.export.cron:0 5 0 * * *}", zone = "${app.export.zone:America/Toronto}")
    public void exportYesterday() {
        if (directory.isBlank()) return;
        LocalDate date = LocalDate.now(zone).minusDays(1);
        try { export(date); }
        catch (Exception e) { log.error("Failed to export cases created on {}", date, e); }
    }

    void export(LocalDate date) throws IOException {
        Path folder = Path.of(directory);
        Files.createDirectories(folder);
        Path destination = folder.resolve("cases-" + date + ".csv");
        if (Files.exists(destination)) return;
        var records = cases.findByCbcNumberIsNotNullAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAscIdAsc(
                date.atStartOfDay(zone).toInstant(), date.plusDays(1).atStartOfDay(zone).toInstant());
        Path temporary = Files.createTempFile(folder, ".cases-" + date + "-", ".tmp");
        try {
            try (var writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8);
                 var csv = new CSVPrinter(writer, CSVFormat.DEFAULT.builder().setHeader(
                         "CaseUUID", "CaseNumber", "FirstName", "LastName", "DOB", "ClientID",
                         "AssignedUsername", "Status", "CreatedAt").get())) {
                for (CaseRecord c : records) csv.printRecord(c.getCaseUuid(), c.getCaseNumber(), c.getFirstName(),
                        c.getLastName(), c.getDob(), c.getClientId(), c.getAssignedUsername(), c.getStatus(), c.getCreatedAt());
            }
            try {
                Files.createLink(destination, temporary);
                log.info("Exported {} cases to {}", records.size(), destination);
            } catch (FileAlreadyExistsException e) { log.info("Case export already exists: {}", destination); }
        } finally { Files.deleteIfExists(temporary); }
    }
}
