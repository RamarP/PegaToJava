package com.example.cases;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="cases", uniqueConstraints=@UniqueConstraint(name="uk_case_identity", columnNames="identity_key"))
public class CaseRecord {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="case_uuid", nullable=false, unique=true) private UUID caseUuid;
    @Column(name="identity_key", nullable=false, length=64) private String identityKey;
    @Column(nullable=false) private String firstName;
    @Column(nullable=false) private String lastName;
    @Column private LocalDate dob;
    @Column(name="assigned_username", length=100) private String assignedUsername;
    @Column(name="workbasket", length=100) private String workbasket;
    @Column(name="client_id", length=100) private String clientId;
    @Column(name="cbc_number") private Long cbcNumber;
    @Column(nullable=false) private Instant createdAt;
    @Column(nullable=false, length=30) private String status;
    protected CaseRecord() {}
    public CaseRecord(String key, String first, String last, LocalDate dob) {
        this.identityKey=key; this.firstName=first; this.lastName=last; this.dob=dob; this.createdAt=Instant.now();
    }
    public Long getId(){return id;}
    public UUID getCaseUuid(){return caseUuid;}
    public String getFirstName(){return firstName;}
    public String getLastName(){return lastName;}
    public LocalDate getDob(){return dob;}
    public String getAssignedUsername(){return assignedUsername;}
    public String getWorkbasket(){return workbasket;}
    public String getCaseNumber(){ return cbcNumber == null ? "KYC-" + id : "CBC-" + cbcNumber; }
    public String getClientId(){return clientId;}
    public String getStatus(){return status;}
    public Instant getCreatedAt(){return createdAt;}
}
