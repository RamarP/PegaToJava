package com.example.cases;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class KycAssignmentTest {
    @Test void assignsAvailableKycCaseToSignedInUser() {
        var repository = mock(CaseRepository.class);
        var jdbc = mock(JdbcTemplate.class);
        var c = new CaseController(repository, mock(ImportService.class), jdbc);
        when(jdbc.update(contains("assigned_username is null"), eq("alice"), eq(42L))).thenReturn(1);
        when(repository.findById(42L)).thenReturn(java.util.Optional.of(mock(CaseRecord.class)));
        var result = c.assignKycToMe(42L, new UsernamePasswordAuthenticationToken("alice", ""));
        assertEquals(HttpStatus.OK, result.getStatusCode());
        verify(jdbc).update(contains("cbc_number is null"), eq("alice"), eq(42L));
    }
    @Test void refusesCaseThatIsAlreadyAssignedOrUnavailable() {
        var repository = mock(CaseRepository.class);
        var jdbc = mock(JdbcTemplate.class);
        var c = new CaseController(repository, mock(ImportService.class), jdbc);
        when(repository.existsById(42L)).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, c.assignKycToMe(42L, new UsernamePasswordAuthenticationToken("bob", "")).getStatusCode());
    }
}
