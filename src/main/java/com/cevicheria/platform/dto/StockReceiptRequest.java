package com.cevicheria.platform.dto;

import com.cevicheria.platform.model.enums.PurchaseType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Ingreso de mercadería en un paso: compra confirmada + lotes con vencimiento. */
public record StockReceiptRequest(
        Long businessId,
        Long branchId,
        Long warehouseId,
        Long supplierId,
        PurchaseType type,
        String series,
        String number,
        String notes,
        List<Line> lines) {

    public record Line(Long ingredientId, BigDecimal quantity, BigDecimal unitCost, LocalDate dueOn) {}
}
