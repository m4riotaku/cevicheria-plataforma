package com.cevicheria.platform.service;

import java.util.List;

import com.cevicheria.platform.model.InventoryOperation;
import com.cevicheria.platform.model.CustomerOrder;
import com.cevicheria.platform.model.Purchase;
import com.cevicheria.platform.model.enums.InventoryOperationStatus;

public interface InventoryOperationService {

    List<InventoryOperation> getAllByBusiness(Long businessId);

    List<InventoryOperation> getByBranch(Long businessId, Long branchId);

    List<InventoryOperation> getByStatus(Long businessId, InventoryOperationStatus status);

    InventoryOperation getById(Long id);

    InventoryOperation save(InventoryOperation operation);

    InventoryOperation update(Long id, InventoryOperation operation);

    void deleteById(Long id);
    void receivePurchase(Purchase purchase);

    void consumeOrder(CustomerOrder order, java.util.List<com.cevicheria.platform.model.OrderItem> lines, String key);

    /**
     * Devuelve al inventario lo que se descontó para los detalles indicados de un pedido
     * (platos que la cocina aún no empezó), a los mismos lotes de donde salió.
     */
    /** Registra una merma: descuenta del lote que vence primero y deja la operación en el kardex. */
    com.cevicheria.platform.dto.WasteResponse registerWaste(com.cevicheria.platform.dto.WasteRequest request);

    void returnOrderItems(CustomerOrder order, java.util.Collection<Long> orderItemIds, String reason);
}
