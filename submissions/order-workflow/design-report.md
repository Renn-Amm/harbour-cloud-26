# StarHarbour Order Workflow — Design Report

## 1. Engine Choice: Temporal

**Why Temporal over the alternatives:**

| Engine | Why chosen / rejected |
|---|---|
| **Temporal** ✅ | Durable code in Java (same language as the rest of the project). Replay-based durability means the workflow literally survives process crashes with zero extra code. Best documentation and active community. |
| Cadence | Same model as Temporal but Temporal is its actively-maintained successor — no reason to use the older version. |
| AWS Step Functions | JSON/ASL is verbose and pushes all logic into Lambdas. Good for simple pipelines; painful for complex conditional flows like F3 (substitution with deadline). Requires AWS account. |
| Azure Durable Functions | Azure dependency, C# primary. Unnecessary for this scenario. |

**Temporal's core guarantee:** Every workflow execution is backed by an append-only event history stored in PostgreSQL. If the worker crashes, the new worker replays that history to reconstruct in-memory state exactly. This is why F6 (crash recovery) is essentially free — we write zero crash-recovery code; Temporal handles it.

---

## 2. Determinism Constraint

Temporal replays workflow code from history on every worker restart or version upgrade. For replay to produce the same sequence of events, **workflow code must be deterministic** — the same inputs always produce the same outputs.

### Rules followed in this implementation

| Rule | What we do |
|---|---|
| Never call `System.currentTimeMillis()` | Use `Workflow.currentTimeMillis()` instead |
| Never use `Thread.sleep()` | Use `Workflow.sleep()` — creates a durable timer stored in Temporal's DB |
| Never call external APIs directly | All I/O goes through Activities, which are called via stubs |
| Never use `Math.random()` | Use `Workflow.newRandom()` if randomness is needed |
| Never read mutable global state | All state lives in local variables replayed from history |

### Why Activities are the boundary
Activities are **not** replayed — they are re-executed if they fail. This is the key split: the workflow is the deterministic coordinator; activities are the non-deterministic I/O. A payment activity may time out and be retried; the workflow simply waits for it to succeed (or exhaust retries) without caring how many network calls happened underneath.

---

## 3. State Machine

```
                         ┌─────────┐
                         │ PLACED  │
                         └────┬────┘
                              │ validateOrder()
                         ┌────▼────┐
                         │VALIDATED│◄──── F3: out of stock
                         └────┬────┘      offer substitution
                              │           wait for response (5 min)
                   reserveInventory()
                         ┌────▼────────────┐
                         │INVENTORY_RESERVED│
                         └────┬────────────┘
                              │ takePayment()   ◄── F1: retry w/ backoff
                              │                 ◄── F2: declined → FAILED
                         ┌────▼────────────┐
                         │ PAYMENT_TAKEN   │
                         └────┬────────────┘
                              │ sendToBaristaQueue()
                         ┌────▼────────┐
                         │  PREPARING  │◄──── wait for BARISTA_READY signal
                         └────┬────────┘      (10 min SLA → escalate)
                              │ baristaReady signal received
                    notifyCustomer()
                         ┌────▼──────────────┐
                         │ READY_FOR_PICKUP  │◄──── wait for COLLECTED signal
                         └────┬──────────────┘      (30 min timer → ABANDONED)
                              │ customerCollected signal received
                    accrueLoyaltyPoints()
                         ┌────▼──────────┐
                         │   COMPLETED   │
                         └───────────────┘

At ANY point before COMPLETED:
  cancelOrder signal → compensation → CANCELLED
```

---

## 4. Compensation / Cancellation Policy

Compensation means undoing already-completed steps when the workflow needs to stop.

| Point of cancellation | Compensation actions |
|---|---|
| Before inventory reserved | Notify customer. No financial action needed. |
| After inventory reserved, before payment | Release inventory. Notify customer. |
| After payment taken | **Refund payment** + release inventory + notify customer. |
| After drinks made (PREPARING) | **Refund payment** + notify customer. Inventory already consumed (drinks made). |
| After READY_FOR_PICKUP (ABANDONED) | **Refund payment** + apply waste policy + notify customer. |

**Key principle:** We only refund if payment was actually taken. We only release inventory if it was actually reserved. The workflow's sequential structure makes this easy — we know exactly which steps completed based on which code line the workflow was at.

---

## 5. Idempotency: No Double Charges

The `takePayment` activity uses `request.orderId` as the **idempotency key** on every call to the Payments API. This is critical for F1 (payment retry):

- Attempt 1 fails (network timeout) → Temporal retries
- Attempt 2 fails (gateway error) → Temporal retries
- Attempt 3 succeeds → charge applied once

Even if Temporal retries the activity 10 times, only **one charge** is applied because the Payments API (from HW1) deduplicates by idempotency key.

---

## 6. Signals vs Polling

External events (barista done, customer collected, cancel) arrive as **Temporal signals** rather than via polling. This is architecturally important:

- **Polling** would require the workflow to repeatedly call an external API to check state — wasting resources and adding latency.
- **Signals** push state into the workflow from outside — the barista app sends one HTTP call to Temporal's API, and the workflow wakes up immediately.

The `Workflow.await()` call blocks the workflow coroutine (not a real thread) until the signal condition is met. On replay, Temporal knows the signal already arrived (it's in the history) and advances past the await instantly.
