package com.cevicheria.platform.dto;

import java.math.BigDecimal;

/** Merma: insumo que se pierde (malogrado, vencido, caído, mal cortado). */
public record WasteRequest(Long businessId, Long branchId, Long ingredientId, BigDecimal quantity, String reason) {}
