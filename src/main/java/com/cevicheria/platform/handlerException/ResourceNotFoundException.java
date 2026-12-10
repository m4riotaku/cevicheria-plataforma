package com.cevicheria.platform.handlerException;

import java.util.Map;

public class ResourceNotFoundException extends RuntimeException {

    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("CustomerOrder", "el pedido"), Map.entry("OrderItem", "el plato del pedido"),
            Map.entry("OrderBill", "la cuenta"), Map.entry("Payment", "el pago"),
            Map.entry("SalesReceipt", "el comprobante"), Map.entry("ReceiptSeries", "la serie"),
            Map.entry("CashShift", "el turno de caja"), Map.entry("CashRegister", "la caja"),
            Map.entry("FinancialAccount", "la cuenta de dinero"), Map.entry("DiningTable", "la mesa"),
            Map.entry("Delivery", "el envío"), Map.entry("DeliveryZone", "la zona de reparto"),
            Map.entry("PreparationArea", "el área de cocina"), Map.entry("Product", "el plato"),
            Map.entry("BranchProduct", "el precio del plato para este canal"), Map.entry("Category", "la categoría"),
            Map.entry("Recipe", "la receta"), Map.entry("Ingredient", "el insumo"),
            Map.entry("InventoryBatch", "el lote"), Map.entry("InventoryBalance", "el stock del insumo"),
            Map.entry("Warehouse", "el almacén"), Map.entry("Supplier", "el proveedor"),
            Map.entry("Purchase", "la compra"), Map.entry("Customer", "el cliente"),
            Map.entry("Employee", "el empleado"), Map.entry("UserAccount", "la cuenta de usuario"),
            Map.entry("SecurityRole", "el rol"), Map.entry("Business", "el negocio"), Map.entry("Branch", "el local"));

    public ResourceNotFoundException(String resource, String field, Object value) {
        super("No se encontró " + NAMES.getOrDefault(resource, "el registro solicitado"));
    }
}
