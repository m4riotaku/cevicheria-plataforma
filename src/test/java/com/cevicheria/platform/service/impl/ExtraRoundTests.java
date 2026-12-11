package com.cevicheria.platform.service.impl;

import com.cevicheria.platform.dto.*;
import com.cevicheria.platform.handlerException.*;
import com.cevicheria.platform.model.*;
import com.cevicheria.platform.model.enums.*;
import com.cevicheria.platform.security.UsersAccessService;
import com.cevicheria.platform.service.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.verify;

/** Platos que el cliente pide después de enviar la primera comanda. */
@SpringBootTest
@Transactional
class ExtraRoundTests {
    @Autowired EntityManager em;
    @Autowired OrdersService orders;
    @Autowired OrdersKitchenService kitchen;
    @Autowired BillingSalesService billing;
    @MockitoBean UsersAccessService access;
    @MockitoBean InventoryOperationService inventory;
    Long b, br, dish, order;

    @BeforeEach
    void data() {
        var business = save(new Business("Cevichería", "Empresa", "20123456786", "RESTAURANTE"));
        var branch = save(new Branch(business, "Centro", "Jr. Lima 123"));
        save(new Employee(business, "Ana", "Ruiz", "DNI", "12345678", java.time.LocalDate.now()));
        var product = save(new Product(business, "Chicha", "CHI", ProductType.PREPARADO, null));
        for (var channel : SalesChannel.values()) {
            var entry = new BranchProduct(business, branch, product, channel);
            entry.changePreparationArea(channel == SalesChannel.MESA ? save(new PreparationArea(business, branch, "Barra"))
                    : em.createQuery("select a from PreparationArea a where a.branch.id = :id", PreparationArea.class)
                    .setParameter("id", branch.getId()).getResultStream().findFirst().orElseGet(() -> save(new PreparationArea(business, branch, "Barra 2"))));
            entry.changePrice(new BigDecimal("8"));
            save(entry);
        }
        b = business.getId();
        br = branch.getId();
        dish = product.getId();
        order = open(SalesChannel.MESA, "a");
        add();
        send();
    }

    @Test
    void addsARoundAfterServingAndKitchenSeesOnlyTheNewDish() {
        serve(lines().getFirst().id());
        assertEquals(OrderStatus.ENTREGADO, status());
        var extra = add();
        assertEquals(OrderItemStatus.PENDIENTE, extra.status());
        assertEquals(OrderStatus.ENTREGADO, status());
        send();
        // Solo se descuenta lo nuevo; lo de la primera comanda ya salió del inventario.
        verify(inventory).consumeOrder(any(), argThat(x -> x.size() == 1 && x.getFirst().getId().equals(extra.id())), eq("VENTA:" + order + ":" + extra.id()));
        assertEquals(OrderStatus.PREPARANDO, status());
        assertEquals(OrderItemStatus.ENTREGADO, lines().getFirst().status());
        assertEquals(0, new BigDecimal("16").compareTo(orders.order(b, br, order).total()));
        serve(extra.id());
        assertEquals(OrderStatus.ENTREGADO, status());
    }

    @Test
    void anUnsentDishDoesNotHoldBackTheOrder() {
        add();
        serve(lines().getFirst().id());
        assertEquals(OrderStatus.ENTREGADO, status());
        assertThrows(BadRequestException.class, this::bill);
    }

    @Test
    void replacesTheUnpaidBillAndKeepsThePaidOne() {
        var first = bill();
        var extra = add();
        assertEquals(OrderBillStates.ANULADA, em.find(OrderBill.class, first.id()).getStatus());
        orders.cancelItem(b, br, extra.id());
        var second = bill();
        assertEquals(2, second.number());
        em.find(OrderBill.class, second.id()).changeStatus(OrderBillStates.PAGADA);
        em.flush();
        assertThrows(ResourceConflictException.class, this::add);
    }

    @Test
    void aSentDishCannotBeChangedAndNothingNewCannotBeSent() {
        var sent = lines().getFirst();
        assertThrows(BadRequestException.class, () -> orders.updateItem(b, br, sent.id(), new OrdersItemUpdateRequest(BigDecimal.TEN, null)));
        assertThrows(BadRequestException.class, () -> orders.confirm(b, br, order));
    }

    @Test
    void refusesMoreDishesWhenTheTakeawayIsGone() {
        order = open(SalesChannel.LLEVAR, "b");
        var line = add();
        send();
        serve(line.id());
        assertThrows(BadRequestException.class, this::add);
    }

    @Test
    void rejectsAPhoneWithLetters() {
        assertThrows(BadRequestException.class, () -> orders.createOrder(new OrdersCreateRequest(b, br, "9", "c", SalesChannel.LLEVAR,
                null, null, null, null, "Ana", "abc-xyz", null, null)));
        assertEquals("+51 942 000 111", orders.createOrder(new OrdersCreateRequest(b, br, "9", "d", SalesChannel.LLEVAR,
                null, null, null, null, "Ana", "+51 942 000 111", null, null)).contactPhone());
    }

    private Long open(SalesChannel channel, String key) {
        return orders.createOrder(new OrdersCreateRequest(b, br, "1", key, channel, null, null, null, null, "Ana", null, null, null)).id();
    }

    private OrdersItemView add() {
        var line = orders.addItem(new OrdersItemRequest(b, br, order, dish, BigDecimal.ONE, null));
        em.flush();
        return line;
    }

    /** Cada paso es una petición aparte: lo anterior ya quedó guardado. */
    private void send() {
        orders.confirm(b, br, order);
        em.flush();
    }

    private BillView bill() {
        return billing.createBill(new BillRequest(b, br, order, null, 1, "Cuenta"));
    }

    private java.util.List<OrdersItemView> lines() {
        return orders.items(b, br, order);
    }

    private OrderStatus status() {
        return orders.order(b, br, order).status();
    }

    private void serve(Long item) {
        for (var next : java.util.List.of(OrderItemStatus.PREPARANDO, OrderItemStatus.LISTO, OrderItemStatus.ENTREGADO)) {
            kitchen.changeStatus(b, br, item, new OrdersKitchenRequest(next, null));
            em.flush();
        }
    }

    private <T> T save(T value) {
        em.persist(value);
        return value;
    }
}
