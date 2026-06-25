package space.harbour.workflow.activities;

import io.temporal.activity.Activity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import space.harbour.workflow.model.OrderRequest;

/**
 * OrderActivitiesImpl — real implementations of all order activities.
 *
 * In a production system these would call real APIs (Payments, Inventory, etc).
 * For this demo they simulate behaviour, including controlled failures that
 * demonstrate each of the F1–F6 scenarios in the assignment.
 *
 * DEMO CONTROL: Set environment variables to trigger specific failure scenarios:
 *   FAIL_PAYMENT_TIMES=3   → payment fails 3 times then succeeds (F1)
 *   PAYMENT_DECLINED=true  → payment permanently declined (F2)
 *   OUT_OF_STOCK=true      → inventory unavailable (F3)
 */
public class OrderActivitiesImpl implements OrderActivities {

    private static final Logger log = LoggerFactory.getLogger(OrderActivitiesImpl.class);

    // Track payment attempt count per order for F1 demo
    private static final java.util.concurrent.ConcurrentHashMap<String, Integer>
        paymentAttempts = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public void validateOrder(OrderRequest request) {
        log.info("[Activity] Validating order {} for store {}", request.orderId, request.storeId);

        // Simulate validation: check that items are valid coffee types
        if (request.items == null || request.items.isEmpty()) {
            throw new RuntimeException("Order has no items");
        }

        java.util.Set<String> validTypes = java.util.Set.of(
            "ESPRESSO", "DOUBLE_ESPRESSO", "AMERICANO", "LATTE",
            "CAPPUCCINO", "FLAT_WHITE", "MOCHA", "CORTADO", "MACCHIATO", "COLD_BREW"
        );

        for (var item : request.items) {
            if (!validTypes.contains(item.coffeeType.toUpperCase())) {
                throw new RuntimeException("Unknown coffee type: " + item.coffeeType);
            }
        }

        log.info("[Activity] Order {} validated successfully", request.orderId);
    }

    @Override
    public boolean reserveInventory(OrderRequest request) {
        log.info("[Activity] Reserving inventory for order {}", request.orderId);

        // F3 demo: set environment variable OUT_OF_STOCK=true to trigger
        if ("true".equalsIgnoreCase(System.getenv("OUT_OF_STOCK"))) {
            log.warn("[Activity] OUT_OF_STOCK mode: returning false for order {}", request.orderId);
            return false;
        }

        // Simulate 500ms inventory system call
        sleep(500);
        log.info("[Activity] Inventory reserved for order {}", request.orderId);
        return true;
    }

    @Override
    public void releaseInventory(OrderRequest request) {
        log.info("[Activity] Releasing inventory for order {}", request.orderId);
        sleep(200);
        log.info("[Activity] Inventory released for order {}", request.orderId);
    }

    @Override
    public boolean takePayment(OrderRequest request) {
        log.info("[Activity] Taking payment for order {} (idempotency key: {})",
            request.orderId, request.orderId);

        // F2 demo: set environment variable PAYMENT_DECLINED=true
        if ("true".equalsIgnoreCase(System.getenv("PAYMENT_DECLINED"))) {
            log.warn("[Activity] PAYMENT_DECLINED mode: payment declined for order {}", request.orderId);
            return false;
        }

        // F1 demo: set FAIL_PAYMENT_TIMES=3 to fail 3 times before succeeding
        String failTimesStr = System.getenv("FAIL_PAYMENT_TIMES");
        if (failTimesStr != null) {
            int failTimes = Integer.parseInt(failTimesStr);
            int attempts = paymentAttempts.merge(request.orderId, 1, Integer::sum);
            if (attempts <= failTimes) {
                log.warn("[Activity] F1 demo: payment attempt {}/{} failing for order {}",
                    attempts, failTimes, request.orderId);
                // Print current attempt info so demo shows retry happening
                int heartbeatAttempt = Activity.getExecutionContext().getInfo().getAttempt();
                log.info("[Activity] Temporal retry attempt #{}", heartbeatAttempt);
                throw new RuntimeException("Payment gateway timeout (attempt " + attempts + ")");
            }
            log.info("[Activity] F1 demo: payment succeeds on attempt {}", attempts);
        }

        // Simulate payment API call (150ms)
        sleep(150);
        log.info("[Activity] Payment SUCCESS for order {} — charge applied with idempotency key: {}",
            request.orderId, request.orderId);
        return true;
    }

    @Override
    public void refundPayment(OrderRequest request) {
        log.info("[Activity] Processing refund for order {}", request.orderId);
        sleep(200);
        log.info("[Activity] Refund issued for order {}", request.orderId);
    }

    @Override
    public void sendToBaristaQueue(OrderRequest request) {
        log.info("[Activity] Sending order {} to barista queue at store {}",
            request.orderId, request.storeId);
        sleep(100);

        // Print the ticket
        StringBuilder ticket = new StringBuilder("\n");
        ticket.append("╔══════════════════════════╗\n");
        ticket.append("║   StarHarbour ORDER      ║\n");
        ticket.append("║  ID: ").append(request.orderId, 0, Math.min(16, request.orderId.length()));
        ticket.append("  ║\n");
        for (var item : request.items) {
            ticket.append("║  ").append(item.quantity).append("x ").append(item.coffeeType);
            ticket.append("          ║\n");
        }
        ticket.append("╚══════════════════════════╝");
        log.info("[Activity] Barista ticket printed:{}", ticket);
    }

    @Override
    public void notifyCustomer(String customerId, String message) {
        log.info("[Activity] Push notification → customer {}: {}", customerId, message);
        // In production: call Firebase FCM / APNS
        sleep(100);
    }

    @Override
    public void notifySubstitutionOffer(String orderId, String customerId) {
        log.info("[Activity] Substitution offer sent to customer {} for order {}", customerId, orderId);
        log.info("[Activity] Customer has {} minutes to respond",
            space.harbour.workflow.workflow.OrderWorkflowImpl.class.equals(Object.class) ? 5 : 5);
        // In production: push notification with accept/decline deep link
    }

    @Override
    public void escalateToManager(String orderId, String reason) {
        log.warn("[Activity] ⚠️  ESCALATION — Order {}: {}", orderId, reason);
        log.warn("[Activity] Manager has been paged via PagerDuty / Slack #barista-escalations");
        // In production: send Slack message, PagerDuty alert, etc.
    }

    @Override
    public int accrueLoyaltyPoints(OrderRequest request) {
        log.info("[Activity] Accruing loyalty points for customer {} (order {})",
            request.customerId, request.orderId);

        // 1 point per £1 spent (simplified)
        double total = request.items.stream()
            .mapToDouble(i -> i.unitPrice * i.quantity)
            .sum();
        int points = (int) total;

        sleep(150);
        log.info("[Activity] Accrued {} loyalty points for customer {}", points, request.customerId);
        return points;
    }

    @Override
    public void applyAbandonedOrderPolicy(String orderId) {
        log.warn("[Activity] Order {} ABANDONED — applying waste policy", orderId);
        log.warn("[Activity] Logging waste + triggering refund + notifying store manager");
        sleep(100);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
