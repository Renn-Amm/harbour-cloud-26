package space.harbour.cloud.payments;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Handles asynchronous bulk payment processing.
 *
 * Flow:
 *   1. submit()       — saves a PENDING BulkRequest to DB, returns requestId immediately
 *   2. processAsync() — @Async: runs on background thread, calls PaymentService per
 *                       payment, then marks the BulkRequest DONE or FAILED
 *
 * No ObjectMapper needed — we store payments as a simple pipe-delimited string
 * to avoid pulling in Jackson (not registered as a bean in this project's webmvc setup).
 */
@Service
public class BulkPaymentService {

    private final BulkRequestRepository bulkRepo;
    private final PaymentService        paymentService;
    private final Clock                 clock;

    public BulkPaymentService(BulkRequestRepository bulkRepo,
                               PaymentService paymentService,
                               Clock clock) {
        this.bulkRepo       = bulkRepo;
        this.paymentService = paymentService;
        this.clock          = clock;
    }

    /**
     * Saves the bulk request to the database synchronously.
     * Returns the new requestId immediately — this is the only work during the HTTP request.
     */
    public String submit(String storeId, List<PaymentRequest> payments) {
        String id = UUID.randomUUID().toString();
        String encoded = encode(payments);
        bulkRepo.save(new BulkRequest(id, storeId, encoded, clock.instant()));
        return id;
    }

    /**
     * Processes each payment on a background thread (@Async).
     * The HTTP response is already sent before this method runs.
     */
    @Async
    public void processAsync(String requestId) {
        BulkRequest request = bulkRepo.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown requestId: " + requestId));
        try {
            List<PaymentRequest> payments = decode(request.getPaymentsJson());
            for (PaymentRequest payment : payments) {
                paymentService.register(request.getStoreId(), null, payment);
            }
            request.markDone(clock.instant());
        } catch (Exception e) {
            request.markFailed(e.getMessage(), clock.instant());
        }
        bulkRepo.save(request);
    }

    /** Lets the client poll the status of a previously submitted bulk request. */
    public Optional<BulkRequest> findById(String requestId) {
        return bulkRepo.findById(requestId);
    }

    // ── Simple encoding — no Jackson needed ──────────────────────────────────
    // Format per payment: "LATTE|3.50|EUR|card-1"
    // Payments separated by newline.

    private static String encode(List<PaymentRequest> payments) {
        return payments.stream()
                .map(p -> p.coffeeType().name() + "|" + p.price() + "|" + p.currency() + "|" + p.loyaltyCardId())
                .collect(Collectors.joining("\n"));
    }

    private static List<PaymentRequest> decode(String encoded) {
        return encoded.lines()
                .filter(line -> !line.isBlank())
                .map(line -> {
                    String[] parts = line.split("\\|", 4);
                    return new PaymentRequest(
                            CoffeeType.valueOf(parts[0]),
                            new java.math.BigDecimal(parts[1]),
                            parts[2],
                            parts[3]
                    );
                })
                .toList();
    }
}
