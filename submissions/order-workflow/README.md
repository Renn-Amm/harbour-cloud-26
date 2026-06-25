# StarHarbour Order-Ahead Workflow

Durable order orchestration built with **Temporal** (Java SDK).

## Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                     TEMPORAL SERVER                             │
│              (event history in PostgreSQL)                      │
└───────────────────────┬─────────────────────────────────────────┘
                        │ gRPC :7233
         ┌──────────────┴──────────────┐
         │         OrderWorker         │  ← ./gradlew runWorker
         │  ┌──────────────────────┐   │
         │  │  OrderWorkflowImpl   │   │  state machine
         │  └──────────────────────┘   │
         │  ┌──────────────────────┐   │
         │  │  OrderActivitiesImpl │   │  all I/O lives here
         │  └──────────────────────┘   │
         └─────────────────────────────┘
                        ▲
         ┌──────────────┴──────────────┐
         │   StartOrder / SendSignal   │  ← ./gradlew startOrder / sendSignal
         └─────────────────────────────┘
```

## Prerequisites

- Java 17+
- Docker Desktop (running)

---

## STEP 1 — Start Temporal

```bash
cd submissions/order-workflow
docker compose up -d
```

Wait ~30 seconds, then open the UI: **http://localhost:8233**

---

## STEP 2 — Start the Worker (keep this terminal open)

```bash
./gradlew runWorker
```

You should see:
```
Worker registered on task queue: starharbour-orders
Waiting for orders...
```

---

## STEP 3 — Place a Happy-Path Order (new terminal)

```bash
./gradlew startOrder -PorderId=order-001
```

Then advance it step by step:
```bash
# Barista finishes making the drinks
./gradlew sendSignal -PorderId=order-001 -Psignal=BARISTA_READY

# Customer collects the order
./gradlew sendSignal -PorderId=order-001 -Psignal=COLLECTED
```

Check the Temporal UI — you'll see the workflow complete with status COMPLETED.

---

## Failure Scenario Demos

### F1 — Payment times out 3 times, then succeeds

```bash
# Terminal 1: start worker with payment failure mode
set FAIL_PAYMENT_TIMES=3  (Windows)
# export FAIL_PAYMENT_TIMES=3  (Mac/Linux)
./gradlew runWorker

# Terminal 2: place the order
./gradlew startOrder -PorderId=order-f1

# Watch Terminal 1 logs — you'll see:
# "F1 demo: payment attempt 1/3 failing"
# "F1 demo: payment attempt 2/3 failing"
# "F1 demo: payment attempt 3/3 failing"
# "F1 demo: payment succeeds on attempt 4"
# Exactly ONE charge — idempotency key = order-f1

./gradlew sendSignal -PorderId=order-f1 -Psignal=BARISTA_READY
./gradlew sendSignal -PorderId=order-f1 -Psignal=COLLECTED
```

### F2 — Payment permanently declined

```bash
set PAYMENT_DECLINED=true
./gradlew runWorker

./gradlew startOrder -PorderId=order-f2
# Workflow ends in FAILED — inventory released, customer notified
```

### F3 — Item out of stock

```bash
set OUT_OF_STOCK=true
./gradlew runWorker

./gradlew startOrder -PorderId=order-f3

# Customer accepts substitution:
./gradlew sendSignal -PorderId=order-f3 -Psignal=SUBSTITUTION_ACCEPT
./gradlew sendSignal -PorderId=order-f3 -Psignal=BARISTA_READY
./gradlew sendSignal -PorderId=order-f3 -Psignal=COLLECTED

# OR: Customer declines / doesn't respond → auto-cancelled after 5 minutes
./gradlew sendSignal -PorderId=order-f3 -Psignal=SUBSTITUTION_DECLINE
```

### F4 — Customer cancels before drinks are made

```bash
./gradlew startOrder -PorderId=order-f4

# Cancel immediately after placing (before barista signal)
./gradlew sendSignal -PorderId=order-f4 -Psignal=CANCEL

# Workflow: refunds payment, releases inventory, status → CANCELLED
```

### F5 — Customer never collects (pickup timer)

For a quick demo, the PICKUP_TIMEOUT in OrderWorkflowImpl.java is set to 30 minutes.
To demo faster, temporarily change it to 1 minute:

```java
// In OrderWorkflowImpl.java, line ~30:
private static final Duration PICKUP_TIMEOUT = Duration.ofMinutes(1); // change from 30
```

Then:
```bash
./gradlew startOrder -PorderId=order-f5
./gradlew sendSignal -PorderId=order-f5 -Psignal=BARISTA_READY
# Don't send COLLECTED — wait 1 minute
# Workflow auto-transitions to ABANDONED with refund
```

### F6 — Worker crashes mid-order

```bash
# Terminal 1: start worker and place order
./gradlew runWorker &
./gradlew startOrder -PorderId=order-f6

# Wait for "Sending to barista queue..." log to appear, then KILL the worker
# (Ctrl+C in Terminal 1, or kill the process)

# Terminal 2: restart the worker
./gradlew runWorker

# Workflow resumes exactly where it left off — no double charges, no lost state
./gradlew sendSignal -PorderId=order-f6 -Psignal=BARISTA_READY
./gradlew sendSignal -PorderId=order-f6 -Psignal=COLLECTED
```

---

## Query Status at Any Time

```bash
./gradlew sendSignal -PorderId=<orderId> -Psignal=STATUS
```

---

## Cleanup

```bash
docker compose down -v
```
