package com.example.cases;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ImportServiceTest {
    @TempDir Path dir;
    private String detail() {
        var fields = new ArrayList<>(List.of("D", "CLIENT-0001", "Avery", "Chen", "1984-07-23", "CA", "ON", "CAD", "Investment Banking", "ACCT-0001", "Active"));
        while (fields.size() < 161) fields.add(fields.size() == 160 ? "" : "F" + fields.size());
        return String.join("|", fields);
    }
    @Test void importsSampleAndPreservesAllFieldsAndHeader() throws Exception {
        var repository = mock(CaseRepository.class);
        when(repository.stageKyc(anyString(), anyString(), anyString(), any(), anyString(), anyString())).thenReturn(1);
        var file = dir.resolve("Test.txt");
        Files.writeString(file, "H|CA-IB-0001|2026-12-17|16:30:00-05:00|2026-12-17|1\n" + detail() + "\n");
        var result = new ImportService(repository, file.toString(), "uuuu-MM-dd").importFile("tester");
        assertTrue(result.errors().isEmpty()); assertEquals(1, result.processed()); assertFalse(Files.exists(file));
        var header = org.mockito.ArgumentCaptor.forClass(String.class); var fields = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(repository).stageKyc(anyString(), eq("Avery"), eq("Chen"), eq(LocalDate.of(1984, 7, 23)), header.capture(), fields.capture());
        var mapper = new ObjectMapper(); assertEquals("CA-IB-0001", mapper.readTree(header.getValue()).get(1).asText());
        assertEquals(161, mapper.readTree(fields.getValue()).size()); assertEquals("", mapper.readTree(fields.getValue()).get(160).asText());
    }
    @Test void leavesInvalidDetailAndReportsFieldCount() throws Exception {
        var repository = mock(CaseRepository.class); var file = dir.resolve("Test.txt");
        Files.writeString(file, "H|metadata\nD|too|few\n");
        var result = new ImportService(repository, file.toString(), "uuuu-MM-dd").importFile("tester");
        assertEquals(0, result.processed()); assertTrue(result.errors().get(0).contains("Expected 161 fields")); assertTrue(Files.exists(file));
        verifyNoInteractions(repository);
    }
    @Test void rejectsMissingHeaderBeforeImporting() throws Exception {
        var repository = mock(CaseRepository.class); var file = dir.resolve("Test.txt"); Files.writeString(file, detail());
        assertThrows(java.io.IOException.class, () -> new ImportService(repository, file.toString(), "uuuu-MM-dd").importFile("tester"));
        verifyNoInteractions(repository); assertTrue(Files.exists(file));
    }
    @Test void rejectsBadDateAndUnexpectedRecord() throws Exception {
        var repository = mock(CaseRepository.class); var file = dir.resolve("Test.txt");
        Files.writeString(file, "H|metadata\n" + detail().replace("1984-07-23", "bad-date") + "\nX|other\n");
        var result = new ImportService(repository, file.toString(), "uuuu-MM-dd").importFile("tester");
        assertEquals(2, result.errors().size()); assertTrue(Files.exists(file)); verifyNoInteractions(repository);
    }
}
