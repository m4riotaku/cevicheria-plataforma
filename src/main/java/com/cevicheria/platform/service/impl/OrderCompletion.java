package com.cevicheria.platform.service.impl;

import com.cevicheria.platform.model.*;
import com.cevicheria.platform.model.enums.*;
import jakarta.persistence.*;

final class OrderCompletion {
    static void afterFulfillment(EntityManager em, CustomerOrder order) {
        em.flush();
        em.refresh(order, LockModeType.PESSIMISTIC_WRITE);
        if (order.getStatus() != OrderStatus.ENTREGADO) return;
        if (order.getSalesChannel() == SalesChannel.DELIVERY && em.createQuery(
                "select d.id from Delivery d where d.order = :o and d.status = :s", Long.class)
                .setParameter("o", order).setParameter("s", DeliveryStatus.ENTREGADO).getResultList().isEmpty()) return;
        var bills = em.createQuery("select b from OrderBill b where b.order = :o and b.status <> :cancelled", OrderBill.class)
                .setParameter("o", order).setParameter("cancelled", OrderBillStates.ANULADA).getResultList();
        if (bills.isEmpty()) return;
        for (var bill : bills) {
            if (bill.getStatus() != OrderBillStates.PAGADA || em.createQuery(
                    "select r.id from SalesReceipt r where r.orderBill = :b and r.status <> :draft and r.status <> :cancelled", Long.class)
                    .setParameter("b", bill).setParameter("draft", SalesReceiptStates.BORRADOR)
                    .setParameter("cancelled", SalesReceiptStates.ANULADO).getResultList().isEmpty()) return;
        }
        order.changeStatus(OrderStatus.CERRADO);
        var table = order.getDiningTable();
        if (table != null) {
            em.refresh(table, LockModeType.PESSIMISTIC_WRITE);
            if (table.getStatus() == DiningTableStatus.OCUPADA) table.changeStatus(DiningTableStatus.DISPONIBLE);
        }
    }
}
