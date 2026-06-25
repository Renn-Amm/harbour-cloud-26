package space.harbour.workflow.workflow;

import io.temporal.activity.ActivityOptions;
import io.temporal.common.RetryOptions;
import io.temporal.workflow.Workflow;
import org.slf4j.Logger;
import space.harbour.workflow.activities.OrderActivities;
import space.harbour.workflow.model.*;

import java.time.Duration;

public class OrderWorkflowImpl implements OrderWorkflow {

    private static final Logger log = Workflow.getLogger(OrderWorkflowImpl.class);

    // ── Timers ───────────────────────────────────────────────────────────────
    private static final Duration PICKUP_TIMEOUT    = Duration.ofMinutes(1);
    private static final Duration BREW_SLA_TIMEOUT  = Duration.ofMinutes(10);
    private static final Duration SUBSTITUTION_DEADLINE = Duration.ofMinutes(5);

    // ── State (survives crashes via Temporal event history replay) ────────────
    private OrderStatus status = OrderStatus.PLACED;
    private String statusMessage = "Order placed, processing...";
    private boolean baristaReadySignalReceived = false;
    private boolean customerCollectedSignalReceived = false;
    private boolean cancelSignalReceived = false;
    private String cancelReason = "";
    private Boolean substitutionResponseReceived = null; // null=pending, true=accept, false=decline

    // ── Activities (all I/O goes through here, never directly in workflow) ────
    private final OrderActivities activities = Workflow.newActivityStub(
        OrderActivities.class,
        ActivityOptions.newBuilder()
            // F1: Payment retried with exponential backoff
            .setRetryOptions(RetryOptions.newBuilder()
                .setInitialInterval(Duration.ofSeconds(2))
                .setMaximumInterval(Duration.ofSeconds(30))
                .setBackoffCoefficient(2.0)
                .setMaximumAttempts(5)
                .build())
            .setStartToCloseTimeout(Duration.ofMinutes(2))
            .build()
    );

    // ── Main workflow method ──────────────────────────────────────────────────

    @Override
    public OrderResult processOrder(OrderRequest request) {
        log.info("Order {} starting workflow", request.orderId);

        // ── STEP 1: Validate the order ────────────────────────────────────────
        setStatus(OrderStatus.PLACED, "Validating order...");
        try {
            activities.validateOrder(request);
        } catch (Exception e) {
            return fail(request.orderId, "Validation failed: " + e.getMessage());
        }

        // Check for cancel signal (can arrive at any point)
        if (cancelSignalReceived) return handleCancellation(request, false);

        // ── STEP 2: Reserve inventory ─────────────────────────────────────────
        setStatus(OrderStatus.VALIDATED, "Reserving inventory...");
        boolean inStock;
        try {
            inStock = activities.reserveInventory(request);
        } catch (Exception e) {
            return fail(request.orderId, "Inventory system error: " + e.getMessage());
        }

        if (!inStock) {
            // F3: Out of stock — offer substitution and wait for customer response
            setStatus(OrderStatus.VALIDATED, "Item out of stock — waiting for customer substitution response...");
            activities.notifySubstitutionOffer(request.orderId, request.customerId);

            boolean responded = Workflow.await(
                SUBSTITUTION_DEADLINE,
                () -> substitutionResponseReceived != null || cancelSignalReceived
            );

            if (!responded || cancelSignalReceived || Boolean.FALSE.equals(substitutionResponseReceived)) {
                // Customer declined or timed out → cancel
                activities.releaseInventory(request);
                activities.notifyCustomer(request.customerId, "Sorry, your order was cancelled due to out-of-stock items.");
                return new OrderResult(request.orderId, OrderStatus.CANCELLED,
                    "Cancelled: item out of stock, no substitution accepted", 0);
            }
            // Customer accepted substitution — continue with modified order
            log.info("Customer accepted substitution for order {}", request.orderId);
        }

        if (cancelSignalReceived) return handleCancellation(request, true); // inventory was reserved

        // ── STEP 3: Take payment ──────────────────────────────────────────────
        // F1: Activities are retried automatically with exponential backoff
        // The idempotency key (orderId) ensures exactly-one charge even on retries
        setStatus(OrderStatus.INVENTORY_RESERVED, "Taking payment...");
        boolean paymentSuccess;
        try {
            paymentSuccess = activities.takePayment(request);
        } catch (Exception e) {
            // F2: Payment permanently declined after all retries
            activities.releaseInventory(request);
            activities.notifyCustomer(request.customerId, "Payment declined. Your order has been cancelled.");
            return new OrderResult(request.orderId, OrderStatus.FAILED,
                "Payment failed: " + e.getMessage(), 0);
        }

        if (!paymentSuccess) {
            activities.releaseInventory(request);
            activities.notifyCustomer(request.customerId, "Payment declined. Please check your payment method.");
            return new OrderResult(request.orderId, OrderStatus.FAILED, "Payment declined", 0);
        }

        if (cancelSignalReceived) {
            // F4: Cancel AFTER payment — must refund
            activities.refundPayment(request);
            activities.releaseInventory(request);
            activities.notifyCustomer(request.customerId, "Order cancelled and refunded.");
            return new OrderResult(request.orderId, OrderStatus.CANCELLED,
                "Cancelled after payment: " + cancelReason + " — refund issued", 0);
        }

        // ── STEP 4: Hand to barista and wait for BARISTA_READY signal ─────────
        setStatus(OrderStatus.PAYMENT_TAKEN, "Sending to barista...");
        activities.sendToBaristaQueue(request);

        setStatus(OrderStatus.PREPARING, "Your drinks are being prepared...");

        // Wait for barista signal with a brew SLA timer
        // F6: If worker crashes here, Temporal replays from history — baristaReadySignalReceived
        // is restored to its last known value, and we resume waiting from the correct point.
        boolean baristaDoneInTime = Workflow.await(
            BREW_SLA_TIMEOUT,
            () -> baristaReadySignalReceived || cancelSignalReceived
        );

        if (cancelSignalReceived) {
            // F4: Cancel while being prepared — refund since payment was taken
            activities.refundPayment(request);
            activities.releaseInventory(request);
            activities.notifyCustomer(request.customerId, "Order cancelled and refunded.");
            return new OrderResult(request.orderId, OrderStatus.CANCELLED,
                "Cancelled during preparation: " + cancelReason + " — refund issued", 0);
        }

        if (!baristaDoneInTime) {
            // Brew SLA breached — escalate but continue waiting
            log.warn("Order {} breached brew SLA, escalating to manager", request.orderId);
            activities.escalateToManager(request.orderId, "Brew SLA exceeded");
            // Continue waiting for barista (don't cancel — just alert)
            Workflow.await(() -> baristaReadySignalReceived || cancelSignalReceived);
        }

        if (cancelSignalReceived) {
            activities.refundPayment(request);
            activities.notifyCustomer(request.customerId, "Order cancelled and refunded.");
            return new OrderResult(request.orderId, OrderStatus.CANCELLED,
                "Cancelled: " + cancelReason + " — refund issued", 0);
        }

        // ── STEP 5: Notify customer drinks are ready ──────────────────────────
        setStatus(OrderStatus.READY_FOR_PICKUP, "Your drinks are ready! Please collect at the counter.");
        activities.notifyCustomer(request.customerId, "Your StarHarbour order is ready for pickup!");

        // ── STEP 6: Wait for pickup (30-minute timer) ─────────────────────────
        // F5: If customer never comes, timer fires and order is abandoned
        boolean collectedInTime = Workflow.await(
            PICKUP_TIMEOUT,
            () -> customerCollectedSignalReceived || cancelSignalReceived
        );

        if (!collectedInTime) {
            // F5: Pickup timer fired — order abandoned
            log.warn("Order {} was never collected — marking ABANDONED", request.orderId);
            activities.applyAbandonedOrderPolicy(request.orderId);
            activities.notifyCustomer(request.customerId,
                "Your order was not collected and has been disposed of. A refund will be processed.");
            activities.refundPayment(request);
            return new OrderResult(request.orderId, OrderStatus.ABANDONED,
                "Order abandoned — not collected within 30 minutes. Refund issued.", 0);
        }

        if (cancelSignalReceived) {
            activities.refundPayment(request);
            return new OrderResult(request.orderId, OrderStatus.CANCELLED,
                "Cancelled at pickup: " + cancelReason + " — refund issued", 0);
        }

        // ── STEP 7: Order collected — accrue loyalty points and close ─────────
        setStatus(OrderStatus.COMPLETED, "Order collected! Adding loyalty points...");
        int loyaltyPoints = activities.accrueLoyaltyPoints(request);

        setStatus(OrderStatus.COMPLETED, "Order complete. Enjoy your coffee!");
        log.info("Order {} completed successfully. Loyalty points earned: {}", request.orderId, loyaltyPoints);

        return new OrderResult(request.orderId, OrderStatus.COMPLETED,
            "Order completed successfully!", loyaltyPoints);
    }

    // ── Signal handlers (called by external events, thread-safe via Temporal) ─

    @Override
    public void baristaReady() {
        log.info("Signal received: barista is ready");
        baristaReadySignalReceived = true;
    }

    @Override
    public void customerCollected() {
        log.info("Signal received: customer collected the order");
        customerCollectedSignalReceived = true;
    }

    @Override
    public void cancelOrder(String reason) {
        log.info("Signal received: order cancelled — {}", reason);
        this.cancelReason = reason;
        this.cancelSignalReceived = true;
    }

    @Override
    public void substitutionResponse(boolean accepted) {
        log.info("Signal received: substitution response = {}", accepted);
        this.substitutionResponseReceived = accepted;
    }

    // ── Query handlers (read-only, no side effects) ───────────────────────────

    @Override
    public OrderStatus getStatus() {
        return status;
    }

    @Override
    public String getStatusMessage() {
        return statusMessage;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void setStatus(OrderStatus newStatus, String message) {
        this.status = newStatus;
        this.statusMessage = message;
        log.info("Status → {} | {}", newStatus, message);
    }

    private OrderResult fail(String orderId, String reason) {
        setStatus(OrderStatus.FAILED, reason);
        return new OrderResult(orderId, OrderStatus.FAILED, reason, 0);
    }

    private OrderResult handleCancellation(OrderRequest request, boolean inventoryReserved) {
        if (inventoryReserved) {
            activities.releaseInventory(request);
        }
        activities.notifyCustomer(request.customerId, "Your order has been cancelled.");
        return new OrderResult(request.orderId, OrderStatus.CANCELLED,
            "Cancelled: " + cancelReason, 0);
    }
}
