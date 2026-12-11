package com.cevicheria.platform.controller;

import com.cevicheria.platform.handlerException.BadRequestException;
import com.cevicheria.platform.handlerException.InvalidEntityDataException;
import com.cevicheria.platform.handlerException.ResourceConflictException;
import com.cevicheria.platform.model.*;
import com.cevicheria.platform.model.enums.*;
import com.cevicheria.platform.security.UsersAccessService;
import com.cevicheria.platform.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class MenuEditTests {
    @Autowired EntityManager em;
    @Autowired MenuDishController menu;
    @Autowired IngredientService ingredients;
    @Autowired OrdersCatalogService catalog;
    @MockitoBean UsersAccessService access;
    Business business;
    Branch branch;
    Category category;
    PreparationArea cold, hot;
    Ingredient fish;
    Product dish;

    @BeforeEach
    void data() {
        business = save(new Business("Cevichería", "Empresa", "20123456786", "RESTAURANTE"));
        branch = save(new Branch(business, "Centro", "Jr. Lima 123"));
        category = save(new Category(business, "Ceviches", CategoryType.PRODUCTO));
        fish = save(new Ingredient(business, "Pescado", "PES", "KG"));
        cold = save(new PreparationArea(business, branch, "Barra fría"));
        hot = save(new PreparationArea(business, branch, "Cocina"));
        dish = save(new Product(business, "Ceviche", "CEV", ProductType.PREPARADO, null));
        var entry = new BranchProduct(business, branch, dish, SalesChannel.MESA);
        entry.changePreparationArea(cold);
        entry.changePrice(new BigDecimal("32"));
        save(entry);
        edit("https://fotos.test/a.jpg", "Clásico", cold.getId());
        em.flush();
    }

    @Test
    void theWholeDishIsEditedAtOnce() {
        edit("", "", hot.getId());
        assertNull(dish.getImageUrl());
        assertNull(dish.getDescription());
        assertEquals(hot, em.createQuery("select x from BranchProduct x where x.product = :p", BranchProduct.class)
                .setParameter("p", dish).getSingleResult().getPreparationArea());
        assertThrows(InvalidEntityDataException.class, () -> edit("javascript:alert(1)", "", null));
        assertThrows(InvalidEntityDataException.class, () -> edit("/menu/photos/../../etc/passwd", "", null));
    }

    @Test
    void onlyADishWithoutOrdersCanBeDeleted() {
        var id = dish.getId();
        menu.delete(id, business.getId(), branch.getId());
        assertNull(em.find(Product.class, id));
        assertEquals(0L, em.createQuery("select count(r) from Recipe r where r.product.id = :id", Long.class).setParameter("id", id).getSingleResult());
    }

    @Test
    void anIngredientInUseKeepsItsUnitAndStaysActive() throws Exception {
        var id = fish.getId();
        assertThrows(ResourceConflictException.class, () -> ingredients.update(id, body("{\"baseUnit\":\"L\",\"active\":true}")));
        var used = assertThrows(ResourceConflictException.class, () -> ingredients.update(id, body("{\"active\":false}")));
        assertTrue(used.getMessage().contains("Ceviche"));
        var now = ingredients.update(id, body("{\"name\":\"Lenguado\",\"baseUnit\":\"KG\",\"active\":true,\"perishable\":false}"));
        assertEquals("Lenguado", now.getName());
        assertFalse(now.isPerishable());
        dish.deactivate();
        assertFalse(ingredients.update(id, body("{\"active\":false}")).isActive());
    }

    @Test
    void anAreaWithDishesIsNotTurnedOff() {
        assertThrows(ResourceConflictException.class, () -> catalog.deactivateArea(business.getId(), branch.getId(), cold.getId()));
        catalog.deactivateArea(business.getId(), branch.getId(), hot.getId());
        assertFalse(hot.isActive());
        catalog.deleteArea(business.getId(), branch.getId(), hot.getId());
        assertNull(em.find(PreparationArea.class, hot.getId()));
    }

    @Test
    void photosAreRecognizedByTheirContent(@TempDir Path folder) {
        var photos = new PhotoStore(folder.toString());
        byte[] jpg = new byte[64];
        jpg[0] = (byte) 0xff; jpg[1] = (byte) 0xd8; jpg[2] = (byte) 0xff;
        var url = photos.save(new ByteArrayInputStream(jpg));
        var name = url.substring(PhotoStore.PATH.length());
        assertTrue(PhotoStore.owns(url) && name.endsWith(".jpg"));
        assertNotNull(photos.find(name));
        assertNull(photos.find("../" + name));
        photos.delete(url);
        assertNull(photos.find(name));
        assertThrows(BadRequestException.class, () -> photos.save(new ByteArrayInputStream("<svg onload=x></svg>".getBytes())));
        assertThrows(BadRequestException.class, () -> photos.save(new ByteArrayInputStream(new byte[3 * 1024 * 1024])));
    }

    private void edit(String image, String description, Long area) {
        menu.update(dish.getId(), new MenuDishController.DishEdit(business.getId(), branch.getId(), "Ceviche", category.getId(),
                image, description, true, area, List.of(new MenuDishController.Part(fish.getId(), BigDecimal.ONE))));
    }

    private Ingredient body(String json) throws Exception {
        return new ObjectMapper().findAndRegisterModules().setVisibility(com.fasterxml.jackson.annotation.PropertyAccessor.FIELD,
                com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility.ANY).readValue(json, Ingredient.class);
    }

    private <T> T save(T entity) {
        em.persist(entity);
        return entity;
    }
}
