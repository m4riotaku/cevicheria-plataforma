package com.cevicheria.platform.dto;

import com.cevicheria.platform.model.enums.PaymentMethod;
import java.math.BigDecimal;

/**
 * Cobro de una cuenta en un solo paso: pago verificado + movimiento de caja + aplicación.
 * Si cualquiera de los pasos falla, no queda nada registrado.
 */
public record CollectionRequest(
        Long businessId,
        Long branchId,
        Long orderBillId,
        String operationKey,
        PaymentMethod paymentMethod,
        Long financialAccountId,
        Long cashShiftId,
        Long customerId,
        BigDecimal amount,
        BigDecimal tip,
        BigDecimal amountReceived,
        BigDecimal changeAmount,
        String externalReference,
        Long responsibleEmployeeId,
        String concept
) {}
