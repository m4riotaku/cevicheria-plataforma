package com.cevicheria.platform.service.impl;

import com.cevicheria.platform.dto.*;
import com.cevicheria.platform.model.*;
import com.cevicheria.platform.model.enums.*;
import com.cevicheria.platform.security.UsersAccessService;
import com.cevicheria.platform.service.OrdersService;
import com.cevicheria.platform.util.AmazonZone;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class SalesTaxTests {
    @Autowired EntityManager em;
    @Autowired OrdersService orders;
    @Autowired SalesTax tax;
    @MockitoBean UsersAccessService access;
    Business business;
    Branch branch;
    Product dish;

    @BeforeEach
    void data() {
        business = save(new Business("Cevichería", "Empresa", "20123456786", "RESTAURANTE"));
        branch = save(new Branch(business, "Centro", "Av. Balta 123"));
        dish = save(new Product(business, "Ceviche", "CEV", ProductType.PREPARADO, null));
        var entry = new BranchProduct(business, branch, dish, SalesChannel.LLEVAR);
        entry.changePreparationArea(save(new PreparationArea(business, branch, "Barra fría")));
        entry.changePrice(new BigDecimal("32"));
        save(entry);
    }

    @Test
    void thePriceAlreadyIncludesTheTaxOutsideTheAmazon() {
        branch.changeDepartment("Lambayeque");
        check(sale("a"), "64.00", "54.24", "9.76", SalesTax.GENERAL);

        tax.declareSmall(business, true);
        var rate = SalesTax.smallRate(SalesTax.today());
        var order = sale("b");
        assertEquals(0, rate.compareTo(line(order).getTaxRate()));
        assertEquals(0, new BigDecimal("64").compareTo(order.getTotal()));

        // El envío lleva la misma tasa y tampoco cambia lo que paga el cliente.
        SalesTax.refresh(em, order, new BigDecimal("5"));
        assertEquals(0, new BigDecimal("69").compareTo(order.getTotal()));
        assertEquals(0, SalesTax.base(new BigDecimal("5"), rate).compareTo(order.getDeliveryFee()));

        tax.declareSmall(business, false);
        assertFalse(tax.small(business.getId()));
        tax.declareSmall(business, true);
        assertTrue(tax.small(business.getId()));
    }

    @Test
    void theAmazonIsExemptOnlyIfEveryActiveBranchIsThere() {
        branch.changeDepartment("San Martín");
        check(sale("a"), "64.00", "64.00", "0", BigDecimal.ZERO);
        assertEquals("20", line(sale("b")).getTaxTreatmentCode());

        var other = save(new Branch(business, "Chiclayo", "Av. Balta 456"));
        assertEquals(AmazonZone.INCOMPLETO, tax.zone(business.getId()));
        assertNull(line(sale("c")).getTaxRate());
        other.changeDepartment("Lambayeque");
        assertEquals(AmazonZone.GRAVADO, tax.zone(business.getId()));
        other.deactivate();
        assertEquals(AmazonZone.EXONERADO, tax.zone(business.getId()));
    }

    @Test
    void theReducedRateFollowsTheLaw() {
        assertEquals(new BigDecimal("0.105"), SalesTax.smallRate(LocalDate.of(2026, 12, 31)));
        assertEquals(new BigDecimal("0.15"), SalesTax.smallRate(LocalDate.of(2027, 1, 1)));
        assertEquals(SalesTax.GENERAL, SalesTax.smallRate(LocalDate.of(2028, 1, 1)));
    }

    private CustomerOrder sale(String key) {
        Long b = business.getId(), br = branch.getId();
        var order = orders.createOrder(new OrdersCreateRequest(b, br, "0001", key, SalesChannel.LLEVAR, null, null, null, null, "Ana", null, null, null));
        var item = orders.addItem(new OrdersItemRequest(b, br, order.id(), dish.getId(), BigDecimal.ONE, null));
        orders.updateItem(b, br, item.id(), new OrdersItemUpdateRequest(new BigDecimal("2"), null));
        return em.find(CustomerOrder.class, order.id());
    }

    private OrderItem line(CustomerOrder order) {
        return em.createQuery("select i from OrderItem i where i.order.id = :id", OrderItem.class).setParameter("id", order.getId()).getSingleResult();
    }

    private void check(CustomerOrder order, String total, String base, String igv, BigDecimal rate) {
        assertEquals(0, new BigDecimal(total).compareTo(order.getTotal()));
        assertEquals(0, new BigDecimal(base).compareTo(order.getSubtotal()));
        assertEquals(0, new BigDecimal(igv).compareTo(order.getTax()));
        assertEquals(0, rate.compareTo(line(order).getTaxRate()));
    }

    private <T> T save(T value) {
        em.persist(value);
        return value;
    }
}
