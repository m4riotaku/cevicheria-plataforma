package com.cevicheria.platform.service.impl;

import com.cevicheria.platform.dto.*;
import com.cevicheria.platform.handlerException.ResourceConflictException;
import com.cevicheria.platform.model.*;
import com.cevicheria.platform.model.enums.*;
import com.cevicheria.platform.service.OrdersService;
import com.cevicheria.platform.security.UsersAccessService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class OrderCancelTests {
    @Autowired EntityManager em;
    @Autowired OrdersService service;
    @MockitoBean UsersAccessService access;
    private Business business;
    private Branch branch;

    @BeforeEach
    void setUp() {
        business = save(new Business("Cevichería", "Empresa", "20123456786", "RESTAURANTE"));
        branch = save(new Branch(business, "Centro", "Jr. Lima 123"));
    }

    @Test
    void cancelsTheUnpaidBillWhenTheCustomerLeaves() {
        var order = sentOrder();
        var bill = save(new OrderBill(business, branch, order, 1));
        em.flush();
        service.cancel(business.getId(), branch.getId(), order.getId(), new OrdersCancelRequest("El cliente se retiró"));
        assertEquals(OrderStatus.ANULADO, order.getStatus());
        assertEquals(OrderBillStates.ANULADA, bill.getStatus());
    }

    @Test
    void refusesToCancelAPaidOrder() {
        var order = sentOrder();
        var bill = save(new OrderBill(business, branch, order, 1));
        bill.changeStatus(OrderBillStates.PAGADA);
        em.flush();
        assertThrows(ResourceConflictException.class, () -> service.cancel(business.getId(), branch.getId(), order.getId(),
                new OrdersCancelRequest("Motivo")));
        assertEquals(OrderStatus.CONFIRMADO, order.getStatus());
    }

    @Test
    void assignsTheNextFreeNumberWhenTheProposedOneIsTaken() {
        assertEquals("0007", create("0007", "a").number());
        assertEquals("0008", create("0007", "b").number());
    }

    @Test
    void keepsTheNameOfWhoPicksUpWithEnye() {
        assertEquals("Íñigo Muñoz", create("0001", "a").contactName());
    }

    private OrdersView create(String number, String key) {
        return service.createOrder(new OrdersCreateRequest(business.getId(), branch.getId(), number, key, SalesChannel.LLEVAR,
                null, null, null, null, "Íñigo Muñoz", null, null, null));
    }

    private CustomerOrder sentOrder() {
        var order = save(new CustomerOrder(business, branch, "P1", "test", SalesChannel.LLEVAR, LocalDateTime.now()));
        order.changeStatus(OrderStatus.CONFIRMADO);
        return order;
    }

    private <T> T save(T entity) {
        em.persist(entity);
        return entity;
    }
}
