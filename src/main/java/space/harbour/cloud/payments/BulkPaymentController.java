package space.harbour.cloud.payments;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * REST API for asynchronous bulk payment processing.
 *
 * <h2>Endpoints</h2>
 * <pre>
 * POST /api/v1/bulk
 *   Body: { "payments": [ { coffeeType, price, currency, loyaltyCardId }, ... ] }
 *   Header: Store-Id: &lt;store-id&gt;
 *   → 202 Accepted  +  { "requestId": "uuid" }
 *
 * GET /api/v1/bulk/{requestId}
 *   → 200 OK  +  { requestId, storeId, status, createdAt, completedAt, errorMessage }
 *      status is one of: PENDING | DONE | FAILED
 * </pre>
 */
@RestController
@RequestMapping("/api/v1/bulk")
@Validated
public class BulkPaymentController {

    static final String STORE_ID_HEADER = "Store-Id";

    private final BulkPaymentService bulkPaymentService;

    public BulkPaymentController(BulkPaymentService bulkPaymentService) {
        this.bulkPaymentService = bulkPaymentService;
    }

    /**
     * Accepts a bulk payment request.
     *
     * <p>Saves the request to Postgres immediately and returns 202 Accepted
     * with a requestId.  Processing happens asynchronously in the background.
     * The client should poll GET /api/v1/bulk/{requestId} to check the status.
     */
    @PostMapping
    public ResponseEntity<Map<String, String>> submitBulk(
            @RequestHeader(STORE_ID_HEADER) @NotBlank(message = "Store-Id header is required") String storeId,
            @Valid @RequestBody BulkPaymentRequest body) {

        String requestId = bulkPaymentService.submit(storeId, body.payments());
        // Fire-and-forget: processAsync runs on a background thread
        bulkPaymentService.processAsync(requestId);

        return ResponseEntity
                .status(HttpStatus.ACCEPTED)   // 202 — work is queued, not yet done
                .body(Map.of("requestId", requestId));
    }

    /**
     * Returns the current status of a previously submitted bulk request.
     * Clients poll this until status is DONE or FAILED.
     */
    @GetMapping("/{requestId}")
    public BulkRequestResponse getStatus(@PathVariable String requestId) {
        return bulkPaymentService.findById(requestId)
                .map(BulkRequestResponse::from)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "No bulk request with id " + requestId));
    }
}
