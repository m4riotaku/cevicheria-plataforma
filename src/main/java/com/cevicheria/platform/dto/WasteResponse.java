package com.cevicheria.platform.dto;

import java.math.BigDecimal;

public record WasteResponse(Long operationId, Long ingredientId, String ingredientName, BigDecimal quantity,
                            BigDecimal cost, BigDecimal remaining) {}
