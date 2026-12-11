package com.cevicheria.platform.service.impl;

import com.cevicheria.platform.handlerException.BadRequestException;
import com.cevicheria.platform.model.*;
import com.cevicheria.platform.service.InventoryBalanceService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class MinimumStockTests {
    @Autowired EntityManager em;
    @Autowired InventoryBalanceService balances;

    @Test
    void changesOnlyTheMinimum() {
        var business = save(new Business("Cevichería", "Empresa", "20123456786", "RESTAURANTE"));
        var branch = save(new Branch(business, "Centro", "Jr. Lima 123"));
        var warehouse = save(new Warehouse(business, branch, "Principal"));
        var ingredient = save(new Ingredient(business, "Limón", "LIM", "KG"));
        var balance = save(new InventoryBalance(business, branch, warehouse, ingredient));
        balance.changeQuantity(new BigDecimal("10"));
        balance.changeAverageCost(new BigDecimal("6.5"));

        balances.changeMinimum(balance.getId(), new BigDecimal("3"));

        assertEquals(0, new BigDecimal("3").compareTo(balance.getMinimumStock()));
        assertEquals(0, new BigDecimal("10").compareTo(balance.getQuantity()));
        assertEquals(0, new BigDecimal("6.5").compareTo(balance.getAverageCost()));
        assertThrows(BadRequestException.class, () -> balances.changeMinimum(balance.getId(), new BigDecimal("-1")));
    }

    private <T> T save(T entity) {
        em.persist(entity);
        return entity;
    }
}
