package space.harbour.workflow.workflow;

import io.temporal.workflow.QueryMethod;
import io.temporal.workflow.SignalMethod;
import io.temporal.workflow.WorkflowInterface;
import io.temporal.workflow.WorkflowMethod;
import space.harbour.workflow.model.OrderRequest;
import space.harbour.workflow.model.OrderResult;
import space.harbour.workflow.model.OrderStatus;

/**
 * The OrderWorkflow interface defines the contract for the durable order workflow.
 *
 * Signals: external events that drive the workflow forward (barista, customer, cancel).
 * Queries: read-only inspection of current state (no side effects).
 * WorkflowMethod: the main entry point that runs the full order lifecycle.
 */
@WorkflowInterface
public interface OrderWorkflow {

    /** Main entry point — runs the entire order lifecycle from PLACED to terminal state. */
    @WorkflowMethod
    OrderResult processOrder(OrderRequest request);

    // ── Signals (external events that push state into the workflow) ──────────

    /** Barista signals that all drinks for this order are ready. */
    @SignalMethod
    void baristaReady();

    /** Customer signals that they have collected the order at the counter. */
    @SignalMethod
    void customerCollected();

    /** Customer or staff cancels the order. Can arrive at any point. */
    @SignalMethod
    void cancelOrder(String reason);

    /**
     * Customer's response to an out-of-stock substitution offer.
     * @param accepted true = accept substitute, false = cancel the order
     */
    @SignalMethod
    void substitutionResponse(boolean accepted);

    // ── Queries (read current state without changing it) ─────────────────────

    /** Returns the current status of the order — safe to call at any time. */
    @QueryMethod
    OrderStatus getStatus();

    /** Returns a human-readable summary of what the order is doing right now. */
    @QueryMethod
    String getStatusMessage();
}
