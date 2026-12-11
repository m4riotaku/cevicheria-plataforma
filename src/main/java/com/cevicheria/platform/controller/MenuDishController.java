package com.cevicheria.platform.controller;

import com.cevicheria.platform.dto.ProductCreateRequest;
import com.cevicheria.platform.model.*;
import com.cevicheria.platform.model.enums.*;
import com.cevicheria.platform.service.ProductService;
import com.cevicheria.platform.service.impl.BillingSupport;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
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
        addParts(new Recipe(business, product, 1, BigDecimal.ONE), dish.parts());
        dish.prices().forEach((channel, price) -> {
            var entry = new BranchProduct(business, branch, product, channel);
            entry.changePreparationArea(area);
            entry.changePrice(price);
            entry.changeTaxTreatmentCode("10");
            em.persist(entry);
        });
        return product.getId();
    }

    record RecipePart(Long ingredientId, String name, String baseUnit, BigDecimal quantity) {}
    record RecipeEdit(Long businessId, Long branchId, List<Part> parts) {}
    record Copy(Long businessId, Long branchId, Long fromBranchId) {}

    @GetMapping("/menu/dishes/{productId}/recipe")
    @Transactional(readOnly = true)
    public List<RecipePart> recipe(@PathVariable Long productId, @RequestParam Long businessId, @RequestParam Long branchId) {
        guard.read(businessId, branchId);
        dish(productId, businessId);
        var current = currentRecipe(productId);
        if (current == null) return List.of();
        return em.createQuery("select i from RecipeIngredient i join fetch i.ingredient where i.recipe.id = :id order by i.id", RecipeIngredient.class)
                .setParameter("id", current.getId()).getResultList().stream()
                .map(i -> new RecipePart(i.getIngredient().getId(), i.getIngredient().getName(), i.getIngredient().getBaseUnit(), i.getBaseQuantity())).toList();
    }

    /** Guarda una versión nueva: los pedidos ya tomados conservan la receta con la que se pidieron. */
    @PutMapping("/menu/dishes/{productId}/recipe")
    @Transactional
    public void changeRecipe(@PathVariable Long productId, @RequestBody RecipeEdit edit) {
        guard.write(edit.businessId(), edit.branchId(), "CONFIGURAR");
        var product = dish(productId, edit.businessId());
        em.lock(product, LockModeType.PESSIMISTIC_WRITE);
        guard.check(product.getType() == ProductType.PREPARADO, "Solo los platos preparados llevan receta");
        guard.check(edit.parts() != null && !edit.parts().isEmpty(), "Agrega insumos a la receta");
        var current = currentRecipe(productId);
        Integer last = em.createQuery("select max(r.version) from Recipe r where r.product.id = :id", Integer.class)
                .setParameter("id", productId).getSingleResult();
        var next = new Recipe(product.getBusiness(), product, last == null ? 1 : last + 1,
                current == null ? BigDecimal.ONE : current.getServings());
        if (current != null) {
            next.changeYieldRatio(current.getYieldRatio());
            next.changeInstructions(current.getInstructions());
        }
        em.createQuery("select r from Recipe r where r.product.id = :id and r.active = true", Recipe.class)
                .setParameter("id", productId).getResultList().forEach(Recipe::deactivate);
        addParts(next, edit.parts());
    }

    /** Pone en este local los platos de otro local de la misma cevichería, con sus precios. No toca los que ya tiene. */
    @PostMapping("/menu/copy")
    @Transactional
    public int copy(@RequestBody Copy copy) {
        var b = copy.businessId();
        var br = copy.branchId();
        guard.write(b, br, "CONFIGURAR");
        guard.read(b, copy.fromBranchId());
        guard.check(!br.equals(copy.fromBranchId()), "Elige un local distinto");
        var business = guard.business(b);
        var branch = guard.branch(b, br);
        var areas = guard.byBranch(PreparationArea.class, b, br).stream().filter(PreparationArea::isActive).toList();
        guard.check(!areas.isEmpty(), "Crea primero las áreas de cocina de este local");
        var here = new HashSet<String>();
        guard.byBranch(BranchProduct.class, b, br).forEach(x -> here.add(x.getProduct().getId() + ":" + x.getSalesChannel()));
        var dishes = new HashSet<Long>();
        for (var source : guard.byBranch(BranchProduct.class, b, copy.fromBranchId())) {
            var product = source.getProduct();
            if (!product.isActive() || here.contains(product.getId() + ":" + source.getSalesChannel())) continue;
            var name = source.getPreparationArea() == null ? "" : kitchen(source.getPreparationArea());
            var entry = new BranchProduct(business, branch, product, source.getSalesChannel());
            entry.changePreparationArea(areas.stream().filter(a -> kitchen(a).equalsIgnoreCase(name)).findFirst().orElse(areas.get(0)));
            entry.changePrice(source.getPrice());
            entry.changeTaxTreatmentCode(source.getTaxTreatmentCode());
            em.persist(entry);
            dishes.add(product.getId());
        }
        return dishes.size();
    }

    /** "Barra fría — Malecón" es la misma clase de área que "Barra fría". */
    private String kitchen(PreparationArea area) {
        return area.getName().split(" — ")[0].trim();
    }

    private Product dish(Long productId, Long businessId) {
        var product = guard.require(Product.class, productId);
        guard.businessScope(product.getBusiness(), businessId);
        return product;
    }

    private Recipe currentRecipe(Long productId) {
        return em.createQuery("select r from Recipe r where r.product.id = :id and r.active = true order by r.version desc", Recipe.class)
                .setParameter("id", productId).setMaxResults(1).getResultStream().findFirst().orElse(null);
    }

    private void addParts(Recipe recipe, List<Part> parts) {
        em.persist(recipe);
        var used = new HashSet<Long>();
        for (var part : parts) {
            var ingredient = guard.require(Ingredient.class, part.ingredientId());
            guard.businessScope(ingredient.getBusiness(), recipe.getBusiness().getId());
            guard.check(ingredient.isActive(), "El insumo " + ingredient.getName() + " está inactivo; cámbialo por otro");
            guard.check(used.add(ingredient.getId()), "El insumo " + ingredient.getName() + " está repetido");
            guard.check(part.quantity() != null && part.quantity().signum() > 0, "Indica una cantidad mayor que cero para " + ingredient.getName());
            em.persist(new RecipeIngredient(recipe.getBusiness(), recipe, ingredient, part.quantity()));
        }
    }
}
