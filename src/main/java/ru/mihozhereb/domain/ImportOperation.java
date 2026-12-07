package ru.mihozhereb.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(name = "import_operation", indexes = @Index(name = "import_operation_user_idx", columnList = "username,id"))
public class ImportOperation {
    public enum Status {
        SUCCESS, FAILED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 7)
    private Status status;

    @Column(nullable = false, length = 64)
    private String username;

    @Column(name = "imported_count")
    private Integer importedCount;

    protected ImportOperation() {
    }

    public ImportOperation(String username, Integer importedCount) {
        this.username = username;
        this.importedCount = importedCount;
        this.status = importedCount == null ? Status.FAILED : Status.SUCCESS;
    }

    public Long getId() {
        return id;
    }

    public Status getStatus() {
        return status;
    }

    public String getUsername() {
        return username;
    }

    public Integer getImportedCount() {
        return importedCount;
    }
}
