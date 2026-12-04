package com.cevicheria.platform.service.impl;

import java.util.List;

import org.springframework.stereotype.Service;

import com.cevicheria.platform.handlerException.ResourceNotFoundException;
import com.cevicheria.platform.model.InventoryBatch;
import com.cevicheria.platform.model.enums.InventoryBatchStatus;
import com.cevicheria.platform.repository.InventoryBatchRepository;
import com.cevicheria.platform.service.InventoryBatchService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class InventoryBatchServiceImpl implements InventoryBatchService {
    private final jakarta.persistence.EntityManager em;

    private final InventoryBatchRepository batchRepository;

    @Override
    public List<InventoryBatch> getAllByBusiness(Long businessId) {
        return batchRepository.findByBusinessId(businessId);
    }

    @Override
    public List<InventoryBatch> getByWarehouse(Long businessId, Long warehouseId) {
        return batchRepository.findByBusinessIdAndWarehouseId(businessId, warehouseId);
    }

    @Override
    public List<InventoryBatch> getByIngredient(Long businessId, Long ingredientId) {
        return batchRepository.findByBusinessIdAndIngredientId(businessId, ingredientId);
    }

    @Override
    public List<InventoryBatch> getByStatus(Long businessId, InventoryBatchStatus status) {
        return batchRepository.findByBusinessIdAndStatus(businessId, status);
    }

    @Override
    public InventoryBatch getById(Long id) {
        return batchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("InventoryBatch", "ID", id));
    }

    @Override
    public InventoryBatch save(InventoryBatch batch) {
        return batchRepository.save(com.cevicheria.platform.util.EntityValidation.forCreate(batch));
    }

    @Override
    public InventoryBatch update(Long id, InventoryBatch batch) {
        InventoryBatch current = getById(id);
        if (batch.getReceivedAt() != null) {
            current.changeReceivedAt(batch.getReceivedAt());
        }
        if (batch.getDueOn() != null) {
            current.changeDueOn(batch.getDueOn());
        }
        if (batch.getOnHandQuantity() != null && batch.getOnHandQuantity().compareTo(current.getOnHandQuantity()) != 0) {
            throw new com.cevicheria.platform.handlerException.BadRequestException(
                    "La cantidad de un lote no se edita: registra una merma o una compra");
        }
        if (batch.getStatus() != null && batch.getStatus() != current.getStatus()) {
            boolean toggle = (batch.getStatus() == com.cevicheria.platform.model.enums.InventoryBatchStatus.BLOQUEADO
                    && current.getStatus() == com.cevicheria.platform.model.enums.InventoryBatchStatus.APTO)
                    || (batch.getStatus() == com.cevicheria.platform.model.enums.InventoryBatchStatus.APTO
                    && current.getStatus() == com.cevicheria.platform.model.enums.InventoryBatchStatus.BLOQUEADO);
            if (!toggle) throw new com.cevicheria.platform.handlerException.BadRequestException(
                    "Un lote solo puede bloquearse o desbloquearse");
            current.changeStatus(batch.getStatus());
        }
        if (batch.getBlockReason() != null) {
            current.changeBlockReason(batch.getBlockReason());
        }
        return batchRepository.save(current);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public InventoryBatch correct(Long id, com.cevicheria.platform.dto.BatchUpdateRequest r) {
        if (r == null) throw new com.cevicheria.platform.handlerException.BadRequestException("Indica qué corregir del lote");
        InventoryBatch current = getById(id);
        // Bloqueo y relectura: una merma o venta concurrente no puede perderse al guardar la corrección.
        em.refresh(current, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (r.dueOn() != null) {
            if (current.getReceivedAt() != null && r.dueOn().isBefore(current.getReceivedAt().toLocalDate()))
                throw new com.cevicheria.platform.handlerException.BadRequestException("El vencimiento no puede ser anterior a la recepción");
            current.changeDueOn(r.dueOn());
        }
        if (r.status() != null && r.status() != current.getStatus()) {
            var apto = com.cevicheria.platform.model.enums.InventoryBatchStatus.APTO;
            var bloqueado = com.cevicheria.platform.model.enums.InventoryBatchStatus.BLOQUEADO;
            boolean toggle = (r.status() == bloqueado && current.getStatus() == apto) || (r.status() == apto && current.getStatus() == bloqueado);
            if (!toggle) throw new com.cevicheria.platform.handlerException.BadRequestException("Un lote solo puede bloquearse o desbloquearse");
            if (r.status() == bloqueado && (r.blockReason() == null || r.blockReason().isBlank()))
                throw new com.cevicheria.platform.handlerException.BadRequestException("Indica por qué se bloquea el lote");
            current.changeStatus(r.status());
            current.changeBlockReason(r.status() == bloqueado ? r.blockReason().trim() : null);
        }
        return batchRepository.save(current);
    }

    @Override
    public void deleteById(Long id) {
        batchRepository.delete(getById(id));
    }
}