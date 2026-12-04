package com.cevicheria.platform.controller;

import com.cevicheria.platform.dto.ProductCreateRequest;
import com.cevicheria.platform.model.*;
import com.cevicheria.platform.model.enums.*;
import com.cevicheria.platform.service.ProductService;
import com.cevicheria.platform.service.impl.BillingSupport;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.*;

@RestController
@RequiredArgsConstructor
public class MenuDishController {
    private final EntityManager em;
    private final BillingSupport guard;
    private final ProductService products;
    record Part(Long ingredientId, BigDecimal quantity) {}
    record Dish(Long businessId, Long branchId, String name, String code, String imageUrl, String description,
                Long categoryId, String categoryName, Long areaId, List<Part> parts, Map<SalesChannel, BigDecimal> prices) {}

    @PostMapping("/menu/dishes")
    @Transactional
    public Long create(@RequestBody Dish dish) {
        var b = dish.businessId();
        var br = dish.branchId();
        guard.write(b, br, "CONFIGURAR");
        var business = guard.business(b);
        var branch = guard.branch(b, br);
        var area = guard.local(PreparationArea.class, dish.areaId(), b, br, PreparationArea::getBusiness, PreparationArea::getBranch);
        guard.check(area.isActive(), "El área debe estar activa");
        guard.check(dish.parts() != null && !dish.parts().isEmpty(), "Agrega insumos a la receta");
        guard.check(dish.prices() != null && !dish.prices().isEmpty(), "Indica el precio de un canal");
        Category category;
        if (dish.categoryId() == null) {
            category = new Category(business, dish.categoryName(), CategoryType.PRODUCTO);
            em.persist(category);
        } else {
            category = guard.require(Category.class, dish.categoryId());
            guard.businessScope(category.getBusiness(), b);
            guard.check(category.isActive() && category.getType() == CategoryType.PRODUCTO, "Elige una categoría de producto activa");
        }
        var product = products.create(new ProductCreateRequest(b, dish.name(), dish.code(), ProductType.PREPARADO,
                category.getId(), null, "UND", dish.imageUrl(), "10", dish.description()));
        var recipe = new Recipe(business, product, 1, BigDecimal.ONE);
        em.persist(recipe);
        var used = new HashSet<Long>();
        for (var part : dish.parts()) {
            var ingredient = guard.require(Ingredient.class, part.ingredientId());
            guard.businessScope(ingredient.getBusiness(), b);
            guard.check(ingredient.isActive() && used.add(ingredient.getId()) && part.quantity() != null && part.quantity().signum() > 0, "Revisa los insumos y cantidades");
            em.persist(new RecipeIngredient(business, recipe, ingredient, part.quantity()));
        }
        dish.prices().forEach((channel, price) -> {
            var entry = new BranchProduct(business, branch, product, channel);
            entry.changePreparationArea(area);
            entry.changePrice(price);
            entry.changeTaxTreatmentCode("10");
            em.persist(entry);
        });
        return product.getId();
    }
}
