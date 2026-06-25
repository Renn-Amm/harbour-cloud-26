package space.harbour.workflow.model;

import java.util.List;

/**
 * Represents a customer's order placed via the mobile app.
 * This is the input to the OrderWorkflow.
 */
public class OrderRequest {
    public String orderId;
    public String storeId;
    public String customerId;
    public String loyaltyCardId;
    public String paymentMethodId;
    public List<OrderItem> items;

    public OrderRequest() {}

    public OrderRequest(String orderId, String storeId, String customerId,
                        String loyaltyCardId, String paymentMethodId, List<OrderItem> items) {
        this.orderId = orderId;
        this.storeId = storeId;
        this.customerId = customerId;
        this.loyaltyCardId = loyaltyCardId;
        this.paymentMethodId = paymentMethodId;
        this.items = items;
    }
}
