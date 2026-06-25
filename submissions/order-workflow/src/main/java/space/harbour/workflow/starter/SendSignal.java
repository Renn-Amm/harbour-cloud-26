package space.harbour.workflow.starter;

import io.temporal.client.WorkflowClient;
import io.temporal.serviceclient.WorkflowServiceStubs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import space.harbour.workflow.model.OrderStatus;
import space.harbour.workflow.worker.OrderWorker;
import space.harbour.workflow.workflow.OrderWorkflow;

/**
 * SendSignal — sends external signals to a running order workflow.
 *
 * Usage:
 *   ./gradlew sendSignal -PorderId=order-001 -Psignal=BARISTA_READY
 *   ./gradlew sendSignal -PorderId=order-001 -Psignal=COLLECTED
 *   ./gradlew sendSignal -PorderId=order-001 -Psignal=CANCEL
 *   ./gradlew sendSignal -PorderId=order-001 -Psignal=STATUS
 *   ./gradlew sendSignal -PorderId=order-001 -Psignal=SUBSTITUTION_ACCEPT
 *   ./gradlew sendSignal -PorderId=order-001 -Psignal=SUBSTITUTION_DECLINE
 */
public class SendSignal {

    private static final Logger log = LoggerFactory.getLogger(SendSignal.class);

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: SendSignal <orderId> <signal>");
            System.err.println("Signals: BARISTA_READY | COLLECTED | CANCEL | STATUS | SUBSTITUTION_ACCEPT | SUBSTITUTION_DECLINE");
            System.exit(1);
        }

        String orderId = args[0];
        String signal  = args[1].toUpperCase();

        WorkflowServiceStubs service = WorkflowServiceStubs.newLocalServiceStubs();
        WorkflowClient client = WorkflowClient.newInstance(service);

        // Get a stub to the existing running workflow (by its workflowId = orderId)
        OrderWorkflow workflow = client.newWorkflowStub(OrderWorkflow.class, orderId);

        switch (signal) {
            case "BARISTA_READY" -> {
                log.info("→ Signalling order {} : barista ready", orderId);
                workflow.baristaReady();
                log.info("✅ Signal sent. Workflow will proceed to READY_FOR_PICKUP.");
            }
            case "COLLECTED" -> {
                log.info("→ Signalling order {} : customer collected", orderId);
                workflow.customerCollected();
                log.info("✅ Signal sent. Workflow will complete and accrue loyalty points.");
            }
            case "CANCEL" -> {
                String reason = args.length > 2 ? args[2] : "customer request";
                log.info("→ Signalling order {} : cancel (reason: {})", orderId, reason);
                workflow.cancelOrder(reason);
                log.info("✅ Cancel signal sent. Workflow will compensate and close.");
            }
            case "SUBSTITUTION_ACCEPT" -> {
                log.info("→ Signalling order {} : substitution accepted", orderId);
                workflow.substitutionResponse(true);
                log.info("✅ Substitution accepted. Order will continue.");
            }
            case "SUBSTITUTION_DECLINE" -> {
                log.info("→ Signalling order {} : substitution declined", orderId);
                workflow.substitutionResponse(false);
                log.info("✅ Substitution declined. Order will be cancelled.");
            }
            case "STATUS" -> {
                OrderStatus status = workflow.getStatus();
                String message = workflow.getStatusMessage();
                log.info("📋 Order {} status: {} — {}", orderId, status, message);
            }
            default -> {
                log.error("Unknown signal: {}. Use BARISTA_READY | COLLECTED | CANCEL | STATUS | SUBSTITUTION_ACCEPT | SUBSTITUTION_DECLINE", signal);
                System.exit(1);
            }
        }
    }
}
