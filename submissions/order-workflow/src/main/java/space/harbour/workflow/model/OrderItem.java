package space.harbour.workflow.model;

/** A single line item in an order (e.g. 2x Latte). */
public class OrderItem {
    public String coffeeType;
    public int quantity;
    public double unitPrice;

    public OrderItem() {}

    public OrderItem(String coffeeType, int quantity, double unitPrice) {
        this.coffeeType = coffeeType;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
    }
}
