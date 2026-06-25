package space.harbour.workflow.worker;

import io.temporal.client.WorkflowClient;
import io.temporal.serviceclient.WorkflowServiceStubs;
import io.temporal.worker.Worker;
import io.temporal.worker.WorkerFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import space.harbour.workflow.activities.OrderActivitiesImpl;
import space.harbour.workflow.workflow.OrderWorkflowImpl;

/**
 * OrderWorker — the long-running process that polls Temporal for work.
 *
 * Run with:  ./gradlew runWorker
 *
 * The worker registers:
 *   - OrderWorkflowImpl  → handles new workflow executions + replay on crash (F6)
 *   - OrderActivitiesImpl → executes activity tasks (payment, inventory, notifications)
 *
 * F6 DEMO: Kill this process mid-order (Ctrl+C) then restart it.
 * Temporal will replay the workflow from its event history — the order continues
 * from exactly where it left off with no duplicate charges and no lost state.
 */
public class OrderWorker {

    private static final Logger log = LoggerFactory.getLogger(OrderWorker.class);
    public static final String TASK_QUEUE = "starharbour-orders";

    public static void main(String[] args) {
        log.info("Starting StarHarbour Order Worker...");
        log.info("Connecting to Temporal at localhost:7233");

        // Connect to Temporal server
        WorkflowServiceStubs service = WorkflowServiceStubs.newLocalServiceStubs();
        WorkflowClient client = WorkflowClient.newInstance(service);

        // Create worker factory and worker for our task queue
        WorkerFactory factory = WorkerFactory.newInstance(client);
        Worker worker = factory.newWorker(TASK_QUEUE);

        // Register workflow and activity implementations
        worker.registerWorkflowImplementationTypes(OrderWorkflowImpl.class);
        worker.registerActivitiesImplementations(new OrderActivitiesImpl());

        log.info("Worker registered on task queue: {}", TASK_QUEUE);
        log.info("Waiting for orders... (press Ctrl+C to stop)");
        log.info("");
        log.info("=== F6 DEMO: Kill this process now and restart to see crash recovery ===");

        // Start polling — this blocks until the process is killed
        factory.start();
    }
}
