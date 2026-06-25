package space.harbour.workflow.starter;

import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowOptions;
import io.temporal.serviceclient.WorkflowServiceStubs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import space.harbour.workflow.model.OrderItem;
import space.harbour.workflow.model.OrderRequest;
import space.harbour.workflow.model.OrderResult;
import space.harbour.workflow.worker.OrderWorker;
import space.harbour.workflow.workflow.OrderWorkflow;

import java.time.Duration;
import java.util.List;

/**
 * StartOrder — places a new coffee order and starts the workflow.
 *
 * Usage:  ./gradlew startOrder -PorderId=order-001
 *
 * The workflow runs asynchronously. This client returns immediately after
 * starting it. Use the Temporal UI (http://localhost:8233) or SendSignal
 * to interact with the running workflow.
 */
public class StartOrder {

    private static final Logger log = LoggerFactory.getLogger(StartOrder.class);

    public static void main(String[] args) {
        String orderId = args.length > 0 ? args[0] : "order-" + System.currentTimeMillis();

        log.info("Placing order: {}", orderId);

        WorkflowServiceStubs service = WorkflowServiceStubs.newLocalServiceStubs();
        WorkflowClient client = WorkflowClient.newInstance(service);

        // Build the order: 2x Latte, 1x Cold Brew (the assignment scenario)
        OrderRequest request = new OrderRequest(
            orderId,
            "store-london-01",
            "customer-alice-001",
            "loyalty-card-alice",
            "card-visa-alice",
            List.of(
                new OrderItem("LATTE", 2, 3.50),
                new OrderItem("COLD_BREW", 1, 4.00)
            )
        );

        // Configure the workflow execution
        WorkflowOptions options = WorkflowOptions.newBuilder()
            .setWorkflowId(orderId)           // orderId = workflowId → exactly one execution per order
            .setTaskQueue(OrderWorker.TASK_QUEUE)
            .setWorkflowExecutionTimeout(Duration.ofHours(2))  // max lifetime of this order
            .build();

        // Get a typed stub and start the workflow asynchronously
        OrderWorkflow workflow = client.newWorkflowStub(OrderWorkflow.class, options);
        WorkflowClient.start(workflow::processOrder, request);

        log.info("✅ Order {} started successfully!", orderId);
        log.info("   View in Temporal UI: http://localhost:8233");
        log.info("   Query status:  ./gradlew sendSignal -PorderId={} -Psignal=STATUS", orderId);
        log.info("   Barista done:  ./gradlew sendSignal -PorderId={} -Psignal=BARISTA_READY", orderId);
        log.info("   Collected:     ./gradlew sendSignal -PorderId={} -Psignal=COLLECTED", orderId);
        log.info("   Cancel:        ./gradlew sendSignal -PorderId={} -Psignal=CANCEL", orderId);
    }
}
