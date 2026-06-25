package space.harbour.workflow.model;

/** The final result of an order workflow execution. */
public class OrderResult {
    public String orderId;
    public OrderStatus finalStatus;
    public String message;
    public int loyaltyPointsEarned;

    public OrderResult() {}

    public OrderResult(String orderId, OrderStatus finalStatus, String message, int loyaltyPointsEarned) {
        this.orderId = orderId;
        this.finalStatus = finalStatus;
        this.message = message;
        this.loyaltyPointsEarned = loyaltyPointsEarned;
    }
}
