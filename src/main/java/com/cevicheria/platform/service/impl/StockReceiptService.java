package com.cevicheria.platform.service.impl;

import com.cevicheria.platform.dto.PurchaseItemRequest;
import com.cevicheria.platform.dto.PurchaseItemResponse;
import com.cevicheria.platform.dto.PurchaseRequest;
import com.cevicheria.platform.dto.PurchaseResponse;
import com.cevicheria.platform.dto.StockReceiptRequest;
import com.cevicheria.platform.handlerException.BadRequestException;
import com.cevicheria.platform.handlerException.ResourceConflictException;
import com.cevicheria.platform.model.InventoryBatch;
import com.cevicheria.platform.model.enums.PurchaseStatus;
import com.cevicheria.platform.service.PurchaseItemService;
import com.cevicheria.platform.service.PurchaseService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ingreso de mercadería atómico. Antes el frontend creaba la compra, sus líneas, la confirmaba y
 * después buscaba cada lote para ponerle vencimiento: si algo fallaba a mitad, el stock ya había
 * subido y el lote quedaba sin vencimiento; al reintentar se duplicaba la compra.
 */
@Service
@RequiredArgsConstructor
public class StockReceiptService {

    private final PurchaseService purchases;
    private final PurchaseItemService items;
    private final EntityManager em;

    @Transactional
    public PurchaseResponse receive(StockReceiptRequest r) {
        if (r == null || r.businessId() == null || r.branchId() == null || r.warehouseId() == null || r.supplierId() == null)
            throw new BadRequestException("Indica local, almacén y proveedor del ingreso");
        if (r.type() == null) throw new BadRequestException("Indica el tipo de comprobante del proveedor");
        String series = r.series() == null || r.series().isBlank() ? "S/N" : r.series().trim().toUpperCase();
        String number = r.number() == null ? "" : r.number().trim();
        if (number.isEmpty()) throw new BadRequestException("Indica el número del comprobante");
        if (r.lines() == null || r.lines().isEmpty()) throw new BadRequestException("Agrega al menos un insumo");
        LocalDate today = LocalDate.now();
        BigDecimal total = BigDecimal.ZERO;
        for (StockReceiptRequest.Line l : r.lines()) {
            if (l == null || l.ingredientId() == null) throw new BadRequestException("Cada línea necesita un insumo");
            if (l.quantity() == null || l.quantity().signum() <= 0) throw new BadRequestException("La cantidad debe ser mayor a cero");
            if (l.unitCost() == null || l.unitCost().signum() < 0) throw new BadRequestException("El costo no puede ser negativo");
            if (l.dueOn() != null && l.dueOn().isBefore(today)) throw new BadRequestException("El vencimiento no puede ser una fecha pasada");
            total = total.add(l.quantity().multiply(l.unitCost()).setScale(2, RoundingMode.HALF_UP));
        }

        // Idempotente: el mismo comprobante del mismo proveedor no se ingresa dos veces.
        List<Long> previous = em.createQuery("select p.id from Purchase p where p.business.id = :b and p.supplier.id = :s "
                        + "and p.type = :t and p.series = :se and p.number = :n", Long.class)
                .setParameter("b", r.businessId()).setParameter("s", r.supplierId()).setParameter("t", r.type())
                .setParameter("se", series).setParameter("n", number).getResultList();
        if (!previous.isEmpty()) {
            PurchaseResponse done = purchases.getById(r.businessId(), previous.get(0));
            if (done.status() == PurchaseStatus.CONFIRMADA && done.branchId().equals(r.branchId())) return done;
            throw new ResourceConflictException("Ese comprobante del proveedor ya está registrado");
        }

        PurchaseResponse purchase = purchases.create(new PurchaseRequest(r.businessId(), r.branchId(), r.supplierId(), null, null,
                r.type(), series, number, today, null, "PEN", total, BigDecimal.ZERO, total, PurchaseStatus.BORRADOR,
                r.notes() == null || r.notes().isBlank() ? "Ingreso registrado desde Inventario" : r.notes().trim()));
        LocalDateTime now = LocalDateTime.now();
        List<Object[]> created = new ArrayList<>();
        for (StockReceiptRequest.Line l : r.lines()) {
            BigDecimal amount = l.quantity().multiply(l.unitCost()).setScale(2, RoundingMode.HALF_UP);
            PurchaseItemResponse item = items.create(new PurchaseItemRequest(r.businessId(), r.branchId(), purchase.id(),
                    l.ingredientId(), r.warehouseId(), now, l.quantity(), l.quantity(), BigDecimal.ZERO, null, null, null,
                    amount, amount, BigDecimal.ZERO, amount, null, null));
            created.add(new Object[]{item.id(), l.dueOn()});
        }
        PurchaseResponse confirmed = purchases.update(r.businessId(), purchase.id(), new PurchaseRequest(null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, PurchaseStatus.CONFIRMADA, null));
        for (Object[] c : created) {
            if (c[1] == null) continue;
            String code = "COMPRA-" + purchase.id() + "-" + c[0];
            em.createQuery("select b from InventoryBatch b where b.business.id = :b and b.code = :c", InventoryBatch.class)
                    .setParameter("b", r.businessId()).setParameter("c", code).getResultStream()
                    .forEach(batch -> batch.changeDueOn((LocalDate) c[1]));
        }
        em.flush();
        return confirmed;
    }
}
