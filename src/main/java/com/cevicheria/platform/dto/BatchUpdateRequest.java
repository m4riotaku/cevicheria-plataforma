package com.cevicheria.platform.dto;

import com.cevicheria.platform.model.enums.InventoryBatchStatus;
import java.time.LocalDate;

/** Lo único que se corrige en un lote: su vencimiento y si está bloqueado (con motivo). */
public record BatchUpdateRequest(LocalDate dueOn, InventoryBatchStatus status, String blockReason) {}
