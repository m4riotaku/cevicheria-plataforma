package com.cevicheria.platform.service.impl;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cevicheria.platform.handlerException.ResourceConflictException;
import com.cevicheria.platform.handlerException.ResourceNotFoundException;
import com.cevicheria.platform.model.Ingredient;
import com.cevicheria.platform.repository.IngredientRepository;
import com.cevicheria.platform.service.IngredientService;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class IngredientServiceImpl implements IngredientService {

    private final IngredientRepository ingredientRepository;
    private final EntityManager em;

    @Override
    public List<Ingredient> getAllByBusiness(Long businessId) {
        return ingredientRepository.findByBusinessId(businessId);
    }

    @Override
    public List<Ingredient> getActiveByBusiness(Long businessId) {
        return ingredientRepository.findByBusinessIdAndActiveTrue(businessId);
    }

    @Override
    public List<Ingredient> getActiveByCategory(Long businessId, Long categoryId) {
        return ingredientRepository.findByBusinessIdAndCategoryIdAndActiveTrue(businessId, categoryId);
    }

    @Override
    public Ingredient getById(Long id) {
        return ingredientRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Ingredient", "ID", id));
    }

    @Override
    public Ingredient getByBusinessAndCode(Long businessId, String code) {
        return ingredientRepository.findByBusinessIdAndCodeIgnoreCase(businessId, code)
                .orElseThrow(() -> new ResourceNotFoundException("Ingredient", "businessId/code", businessId + "/" + code));
    }

    @Override
    public Ingredient save(Ingredient ingredient) {
        if (ingredient.getId() != null) throw new com.cevicheria.platform.handlerException.BadRequestException("Para crear no se envía id");
        ingredient.changeName(ingredient.getName());
        ingredient.changeCode(ingredient.getCode());
        ingredient.changeBaseUnit(ingredient.getBaseUnit());
        return ingredientRepository.save(ingredient);
    }

    @Override
    @Transactional
    public Ingredient update(Long id, Ingredient ingredient) {
        Ingredient current = getById(id);
        if (ingredient.getBaseUnit() != null && !ingredient.getBaseUnit().trim().equalsIgnoreCase(current.getBaseUnit()) && used(id)) {
            throw new ResourceConflictException("Este insumo ya tiene ingresos o recetas en " + current.getBaseUnit()
                    + ". No se puede cambiar su unidad; crea otro insumo");
        }
        if (!ingredient.isActive() && current.isActive()) {
            List<String> dishes = dishesUsing(id);
            if (!dishes.isEmpty()) throw new ResourceConflictException("Todavía lo usan: " + String.join(", ", dishes.subList(0, Math.min(3, dishes.size())))
                    + (dishes.size() > 3 ? " y " + (dishes.size() - 3) + " más" : "") + ". Cambia esas recetas o desactiva los platos primero");
        }
        if (ingredient.getName() != null) {
            current.changeName(ingredient.getName());
        }
        if (ingredient.getCode() != null) {
            current.changeCode(ingredient.getCode());
        }
        if (ingredient.getCategory() != null) {
            current.changeCategory(ingredient.getCategory());
        }
        if (ingredient.getBaseUnit() != null) {
            current.changeBaseUnit(ingredient.getBaseUnit());
        }
        if (ingredient.isPerishable()) {
            current.enablePerishable();
        } else {
            current.disablePerishable();
        }
        if (ingredient.isActive()) {
            current.activate();
        } else {
            current.deactivate();
        }
        return ingredientRepository.save(current);
    }

    @Override
    public void deleteById(Long id) {
        ingredientRepository.delete(getById(id));
    }

    /** Con saldos o recetas, cambiar la unidad convertiría 50 kg en 50 litros. */
    private boolean used(Long id) {
        return em.createQuery("select count(x) from InventoryBalance x where x.ingredient.id = :id", Long.class)
                .setParameter("id", id).getSingleResult() > 0
                || em.createQuery("select count(x) from RecipeIngredient x where x.ingredient.id = :id", Long.class)
                .setParameter("id", id).getSingleResult() > 0;
    }

    private List<String> dishesUsing(Long id) {
        return em.createQuery("select distinct p.name from RecipeIngredient x join x.recipe r join r.product p "
                + "where x.ingredient.id = :id and r.active = true and p.active = true order by p.name", String.class)
                .setParameter("id", id).getResultList();
    }
}