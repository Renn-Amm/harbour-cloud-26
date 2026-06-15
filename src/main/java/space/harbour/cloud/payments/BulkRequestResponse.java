package space.harbour.cloud.payments;

import java.time.Instant;

/**
 * API response shape for bulk request status queries.
 */
public record BulkRequestResponse(
        String requestId,
        String storeId,
        BulkRequest.Status status,
        Instant createdAt,
        Instant completedAt,
        String errorMessage
) {
    public static BulkRequestResponse from(BulkRequest r) {
        return new BulkRequestResponse(
                r.getId(),
                r.getStoreId(),
                r.getStatus(),
                r.getCreatedAt(),
                r.getCompletedAt(),
                r.getErrorMessage()
        );
    }
}
