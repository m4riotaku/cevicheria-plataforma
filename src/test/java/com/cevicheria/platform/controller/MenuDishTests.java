package com.cevicheria.platform.controller;

import com.cevicheria.platform.dto.SeriesRequest;
import com.cevicheria.platform.handlerException.BadRequestException;
import com.cevicheria.platform.handlerException.ResourceConflictException;
import com.cevicheria.platform.model.*;
import com.cevicheria.platform.model.enums.*;
import com.cevicheria.platform.security.UsersAccessService;
import com.cevicheria.platform.service.BillingConfigurationService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class MenuDishTests {
    @Autowired EntityManager em;
    @Autowired MenuDishController menu;
    @Autowired BillingConfigurationService billing;
    @MockitoBean UsersAccessService access;
    Business business;
    Branch first, second;
    Ingredient fish, lemon;
    Product dish;

    @BeforeEach
    void data() {
        business = save(new Business("Cevichería", "Empresa", "20123456786", "RESTAURANTE"));
        first = save(new Branch(business, "Centro", "Jr. Lima 123"));
        second = save(new Branch(business, "Malecón", "Jr. Lima 456"));
        fish = save(new Ingredient(business, "Pescado", "PES", "KG"));
        lemon = save(new Ingredient(business, "Limón", "LIM", "KG"));
        dish = save(new Product(business, "Ceviche", "CEV", ProductType.PREPARADO, null));
        var area = save(new PreparationArea(business, first, "Barra fría"));
        for (var channel : List.of(SalesChannel.MESA, SalesChannel.LLEVAR)) {
            var entry = new BranchProduct(business, first, dish, channel);
            entry.changePreparationArea(area);
            entry.changePrice(new BigDecimal("32"));
            save(entry);
        }
        em.flush();
    }

    @Test
    void aNewRecipeReplacesTheOldOneWithoutErasingIt() {
        change(part(fish, "0.25"));
        change(part(fish, "0.3"), part(lemon, "0.1"));

        var now = menu.recipe(dish.getId(), business.getId(), first.getId());
        assertEquals(List.of("Pescado", "Limón"), now.stream().map(MenuDishController.RecipePart::name).toList());
        assertEquals(0, new BigDecimal("0.3").compareTo(now.get(0).quantity()));
        var all = em.createQuery("select r from Recipe r where r.product.id = :id order by r.version", Recipe.class)
                .setParameter("id", dish.getId()).getResultList();
        assertEquals(List.of(false, true), all.stream().map(Recipe::isActive).toList());

        assertThrows(BadRequestException.class, () -> change());
        assertThrows(BadRequestException.class, () -> change(part(fish, "0")));
        assertThrows(BadRequestException.class, () -> change(part(fish, "1"), part(fish, "2")));
    }

    @Test
    void anotherBranchCanTakeTheMenuOnce() {
        var copy = new MenuDishController.Copy(business.getId(), second.getId(), first.getId());
        assertThrows(BadRequestException.class, () -> menu.copy(copy));
        var bar = save(new PreparationArea(business, second, "Cocina"));
        var cold = save(new PreparationArea(business, second, "Barra fría — Malecón"));

        assertEquals(1, menu.copy(copy));
        assertEquals(0, menu.copy(copy));

        var entries = em.createQuery("select x from BranchProduct x where x.branch.id = :id", BranchProduct.class)
                .setParameter("id", second.getId()).getResultList();
        assertEquals(2, entries.size());
        assertTrue(entries.stream().allMatch(x -> x.getPreparationArea() == cold && x.getPreparationArea() != bar
                && new BigDecimal("32").compareTo(x.getPrice()) == 0));
    }

    @Test
    void everyBranchGetsItsOwnSeries() {
        assertEquals("B001", series(first, "BOLETA", null));
        assertEquals("B002", series(second, "BOLETA", null));
        assertEquals("F001", series(second, "FACTURA", ""));
        assertThrows(ResourceConflictException.class, () -> series(second, "BOLETA", "b001"));
    }

    private String series(Branch branch, String type, String code) {
        return billing.createSeries(new SeriesRequest(business.getId(), branch.getId(), type, code, true)).series();
    }

    private void change(MenuDishController.Part... parts) {
        menu.changeRecipe(dish.getId(), new MenuDishController.RecipeEdit(business.getId(), first.getId(), List.of(parts)));
    }

    private MenuDishController.Part part(Ingredient ingredient, String quantity) {
        return new MenuDishController.Part(ingredient.getId(), new BigDecimal(quantity));
    }

    private <T> T save(T entity) {
        em.persist(entity);
        return entity;
    }
}
