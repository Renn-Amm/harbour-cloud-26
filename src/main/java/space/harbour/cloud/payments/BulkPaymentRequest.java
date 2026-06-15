package space.harbour.cloud.payments;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * The JSON body for POST /api/v1/bulk.
 * Contains a list of individual payment requests to process asynchronously.
 *
 * Example body:
 * <pre>
 * {
 *   "payments": [
 *     { "coffeeType": "LATTE", "price": 3.50, "currency": "EUR", "loyaltyCardId": "card-1" },
 *     { "coffeeType": "ESPRESSO", "price": 2.00, "currency": "EUR", "loyaltyCardId": "card-2" }
 *   ]
 * }
 * </pre>
 */
public record BulkPaymentRequest(
        @NotEmpty(message = "payments list must not be empty")
        @Valid
        List<PaymentRequest> payments
) {}
