package com.example.cases;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ImportServiceTest {
    @TempDir Path dir;
    @Test void movesSuccessfulFileAndPreservesPreviousArchives() throws Exception {
        var repository = mock(CaseRepository.class);
        when(repository.upsert(any(), anyString(), anyString(), anyString(), any(), any(), anyString())).thenReturn(1);
        var file = dir.resolve("Test.csv");
        var service = new ImportService(repository, file.toString(), "MM/dd/uuuu");
        for (int i = 0; i < 2; i++) {
            Files.writeString(file, "FirstName,LastName,DOB\nJane,Doe,10/01/1990\n");
            assertTrue(service.importFile("tester").errors().isEmpty());
            assertFalse(Files.exists(file));
        }
        try (var files = Files.list(dir.resolve("Done"))) { assertEquals(2, files.count()); }
        verify(repository, times(2)).upsert(any(), anyString(), anyString(), anyString(), any(), any(), anyString());
    }
    @Test void leavesInvalidFileForCorrection() throws Exception {
        var file = dir.resolve("Test.csv");
        Files.writeString(file, "FirstName,LastName,DOB\nJane,Doe,invalid\n");
        var result = new ImportService(mock(CaseRepository.class), file.toString(), "MM/dd/uuuu").importFile("tester");
        assertEquals(1, result.errors().size());
        assertTrue(Files.exists(file));
        assertFalse(Files.exists(dir.resolve("Done")));
    }
}
