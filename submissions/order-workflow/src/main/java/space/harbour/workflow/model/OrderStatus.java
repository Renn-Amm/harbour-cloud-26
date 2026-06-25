package space.harbour.workflow.model;

/**
 * All possible states of an order.
 * This is the single source of truth for where the order is.
 */
public enum OrderStatus {
    PLACED,           // Order received, not yet validated
    VALIDATED,        // Items and store confirmed
    INVENTORY_RESERVED, // Stock held for this order
    PAYMENT_TAKEN,    // Card charged successfully
    PREPARING,        // Barista is making the drinks
    READY_FOR_PICKUP, // Drinks ready, customer notified
    COMPLETED,        // Customer collected, loyalty points added
    FAILED,           // Payment declined or unrecoverable error
    CANCELLED,        // Customer cancelled
    ABANDONED         // Customer never collected within pickup window
}
