package space.harbour.cloud.payments;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A bulk payment request persisted to the database.
 *
 * <p>When the store submits a CSV batch, one BulkRequest row is created
 * immediately and its id is returned to the caller.  A background worker
 * then processes each payment and flips the status to DONE (or FAILED).
 *
 * <p>This is the async pattern:
 * <pre>
 *   POST /api/v1/bulk  →  202 Accepted  +  { "requestId": "..." }
 *   GET  /api/v1/bulk/{id}  →  { "status": "PENDING" | "DONE" | "FAILED" }
 * </pre>
 */
@Entity
@Table(name = "bulk_requests")
public class BulkRequest {

    public enum Status { PENDING, DONE, FAILED }

    @Id
    private String id;

    @Column(nullable = false)
    private String storeId;

    /** Raw JSON array of payment rows — stored as text, processed later. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String paymentsJson;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant completedAt;

    /** Error message if status is FAILED. */
    private String errorMessage;

    protected BulkRequest() {}

    public BulkRequest(String id, String storeId, String paymentsJson, Instant createdAt) {
        this.id           = id;
        this.storeId      = storeId;
        this.paymentsJson = paymentsJson;
        this.status       = Status.PENDING;
        this.createdAt    = createdAt;
    }

    public String getId()           { return id; }
    public String getStoreId()      { return storeId; }
    public String getPaymentsJson() { return paymentsJson; }
    public Status getStatus()       { return status; }
    public Instant getCreatedAt()   { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }
    public String getErrorMessage() { return errorMessage; }

    public void markDone(Instant now) {
        this.status      = Status.DONE;
        this.completedAt = now;
    }

    public void markFailed(String reason, Instant now) {
        this.status       = Status.FAILED;
        this.errorMessage = reason;
        this.completedAt  = now;
    }
}
