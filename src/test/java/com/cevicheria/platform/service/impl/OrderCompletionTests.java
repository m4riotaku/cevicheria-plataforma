package com.cevicheria.platform.service.impl;

import com.cevicheria.platform.model.*;
import com.cevicheria.platform.model.enums.*;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.LocalDateTime;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@Transactional
class OrderCompletionTests {
    @Autowired EntityManager em;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void closesAfterBothPaymentReceiptAndDelivery(boolean prepaid) {
        var business = save(new Business("Cevichería", "Empresa", "20123456786", "RESTAURANTE"));
        var branch = save(new Branch(business, "Centro", "Jr. Lima 123"));
        var order = save(new CustomerOrder(business, branch, "P1", "test", SalesChannel.DELIVERY, LocalDateTime.now()));
        var zone = save(new DeliveryZone(business, branch, "Centro", 20));
        var delivery = save(new Delivery(business, branch, order, zone, null, "Jr. Lima 123", 20));
        var bill = save(new OrderBill(business, branch, order, 1));
        var series = save(new ReceiptSeries(business, branch, "BOLETA", "B001"));
        var receipt = save(new SalesReceipt(business, branch, series, 1L, LocalDateTime.now()));
        receipt.changeOrderBill(bill);
        if (prepaid) {
            bill.changeStatus(OrderBillStates.PAGADA);
            receipt.changeStatus(SalesReceiptStates.EMITIDO);
            order.changeStatus(OrderStatus.LISTO);
            OrderCompletion.afterFulfillment(em, order);
            assertEquals(OrderStatus.LISTO, order.getStatus());
        }
        delivery.changeStatus(DeliveryStatus.ENTREGADO);
        order.changeStatus(OrderStatus.ENTREGADO);
        OrderCompletion.afterFulfillment(em, order);
        if (!prepaid) {
            assertEquals(OrderStatus.ENTREGADO, order.getStatus());
            bill.changeStatus(OrderBillStates.PAGADA);
            receipt.changeStatus(SalesReceiptStates.EMITIDO);
            OrderCompletion.afterFulfillment(em, order);
        }
        assertEquals(OrderStatus.CERRADO, order.getStatus());
        OrderCompletion.afterFulfillment(em, order);
        assertEquals(OrderStatus.CERRADO, order.getStatus());
    }

    private <T> T save(T entity) {
        em.persist(entity);
        return entity;
    }
}
