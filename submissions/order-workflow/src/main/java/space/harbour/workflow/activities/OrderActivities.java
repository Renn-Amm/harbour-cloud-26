package space.harbour.workflow.activities;

import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityMethod;
import space.harbour.workflow.model.OrderRequest;

/**
 * All side effects (I/O, HTTP calls, DB writes, notifications) live here.
 * Activities can fail, retry, and time out. The workflow stays clean.
 */
@ActivityInterface
public interface OrderActivities {

    /** Validate coffee types are on the menu and the store is open. */
    @ActivityMethod
    void validateOrder(OrderRequest request);

    /**
     * Reserve stock (beans, milk, cups) for this order.
     * @return true if all items are in stock, false if any item is out of stock
     */
    @ActivityMethod
    boolean reserveInventory(OrderRequest request);

    /** Release previously reserved inventory (on cancel or failure). */
    @ActivityMethod
    void releaseInventory(OrderRequest request);

    /**
     * Call the StarHarbour Payments API (POST /api/v1/payments).
     * Uses the orderId as the Idempotency-Key so retries never double-charge.
     * @return true if payment succeeded, false if declined
     * @throws RuntimeException if the payment gateway is unavailable (will be retried)
     */
    @ActivityMethod
    boolean takePayment(OrderRequest request);

    /** Refund the payment for this order. */
    @ActivityMethod
    void refundPayment(OrderRequest request);

    /** Push the order ticket to the barista queue display. */
    @ActivityMethod
    void sendToBaristaQueue(OrderRequest request);

    /** Send a push notification to the customer's mobile app. */
    @ActivityMethod
    void notifyCustomer(String customerId, String message);

    /** Notify the customer that an item is out of stock and offer a substitution. */
    @ActivityMethod
    void notifySubstitutionOffer(String orderId, String customerId);

    /** Escalate a slow order to the manager (SLA breach). */
    @ActivityMethod
    void escalateToManager(String orderId, String reason);

    /**
     * Add loyalty points to the customer's account after successful pickup.
     * @return number of points earned
     */
    @ActivityMethod
    int accrueLoyaltyPoints(OrderRequest request);

    /** Apply the abandoned-order policy (waste logging, optional refund trigger). */
    @ActivityMethod
    void applyAbandonedOrderPolicy(String orderId);
}
