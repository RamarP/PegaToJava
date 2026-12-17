package com.example.cases;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

public interface CaseRepository extends JpaRepository<CaseRecord, Long>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<CaseRecord> {
    java.util.List<CaseRecord> findByCbcNumberIsNotNullAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAscIdAsc(Instant start, Instant end);
    org.springframework.data.domain.Page<CaseRecord> findByClientIdIsNull(org.springframework.data.domain.Pageable pageable);
    org.springframework.data.domain.Page<CaseRecord> findByAssignedUsername(String assignedUsername, org.springframework.data.domain.Pageable pageable);
    @Query(value="select c.* from cases c where c.workbasket = 'Compliance Approval' order by c.created_at, c.id", countQuery="select count(*) from cases c where c.workbasket = 'Compliance Approval'", nativeQuery=true)
    org.springframework.data.domain.Page<CaseRecord> findComplianceWorkbasket(org.springframework.data.domain.Pageable pageable);
    @Query(value="SELECT c.* FROM cases c JOIN app_users u ON u.username = c.assigned_username JOIN app_users m ON m.username = :manager WHERE (u.manager_username = :manager OR (m.role = 'MUTUAL_FUND_REPRESENTATIVE' AND EXISTS (SELECT 1 FROM representative_assistants ra WHERE ra.representative_username = :manager AND ra.assistant_username = u.username))) AND (m.role <> 'MUTUAL_FUND_REPRESENTATIVE' OR c.client_id IS NOT NULL)", countQuery="SELECT count(*) FROM cases c JOIN app_users u ON u.username = c.assigned_username JOIN app_users m ON m.username = :manager WHERE (u.manager_username = :manager OR (m.role = 'MUTUAL_FUND_REPRESENTATIVE' AND EXISTS (SELECT 1 FROM representative_assistants ra WHERE ra.representative_username = :manager AND ra.assistant_username = u.username))) AND (m.role <> 'MUTUAL_FUND_REPRESENTATIVE' OR c.client_id IS NOT NULL)", nativeQuery=true)
    org.springframework.data.domain.Page<CaseRecord> findTeamCases(@Param("manager") String manager, org.springframework.data.domain.Pageable pageable);
    @Modifying @Transactional
    @Query(value="""
        INSERT INTO kyc_import_record(identity_key, first_name, last_name, dob, file_header_fields, detail_fields)
        VALUES (:key, :first, :last, :dob, cast(:header as jsonb), cast(:detail as jsonb))
        ON CONFLICT (identity_key) DO UPDATE SET first_name = EXCLUDED.first_name, last_name = EXCLUDED.last_name, dob = EXCLUDED.dob, file_header_fields = EXCLUDED.file_header_fields, detail_fields = EXCLUDED.detail_fields, imported_at = now()
        WHERE kyc_import_record.case_id IS NULL
        """, nativeQuery=true)
    int stageKyc(@Param("key") String key, @Param("first") String first, @Param("last") String last, @Param("dob") LocalDate dob, @Param("header") String header, @Param("detail") String detail);
    @Modifying @Transactional
    @Query("update CaseRecord c set c.status = :status where c.id = :id and c.assignedUsername = :actor and c.status in ('NEW', 'Open-Draft')")
    int updateStatus(@Param("id") Long id, @Param("status") String status, @Param("actor") String actor);

    @Modifying @Transactional
    @Query(value="WITH audit_context AS (SELECT set_config('app.audit_actor', :actor, true)) INSERT INTO cases (case_uuid, identity_key, first_name, last_name, dob, created_at, status) SELECT :uuid, :key, :first, :last, :dob, :created, 'NEW' FROM audit_context ON CONFLICT (identity_key) DO UPDATE SET first_name = EXCLUDED.first_name, last_name = EXCLUDED.last_name, dob = EXCLUDED.dob WHERE cases.status = 'NEW'", nativeQuery=true)
    int upsert(@Param("uuid") UUID uuid, @Param("key") String key, @Param("first") String first, @Param("last") String last, @Param("dob") LocalDate dob, @Param("created") Instant created, @Param("actor") String actor);
}
