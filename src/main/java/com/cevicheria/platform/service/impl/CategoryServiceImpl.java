package com.cevicheria.platform.service.impl;

import java.util.List;

import org.springframework.stereotype.Service;

import com.cevicheria.platform.handlerException.ResourceNotFoundException;
import com.cevicheria.platform.model.Category;
import com.cevicheria.platform.repository.CategoryRepository;
import com.cevicheria.platform.service.CategoryService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;
    private final jakarta.persistence.EntityManager em;

    @Override
    public List<Category> getAllByBusiness(Long businessId) {
        return categoryRepository.findByBusinessId(businessId);
    }

    @Override
    public List<Category> getActiveByBusiness(Long businessId) {
        return categoryRepository.findByBusinessIdAndActiveTrue(businessId);
    }

    @Override
    public Category getById(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category", "ID", id));
    }

    @Override
    public Category save(Category category) {
        if (category.getId() != null) throw new com.cevicheria.platform.handlerException.BadRequestException("Para crear no se envía id");
        category.changeName(category.getName());
        category.changeType(category.getType());
        return categoryRepository.save(category);
    }

    @Override
    public Category update(Long id, Category category) {
        Category current = getById(id);
        if (category.getName() != null) {
            current.changeName(category.getName());
        }
        if (category.getType() != null && category.getType() != current.getType()) {
            if (used(id)) throw new com.cevicheria.platform.handlerException.ResourceConflictException("Esta categoría ya se usa; no se puede cambiar su tipo");
            current.changeType(category.getType());
        }
        if (category.isActive()) {
            current.activate();
        } else {
            current.deactivate();
        }
        return categoryRepository.save(current);
    }

    @Override
    public void deleteById(Long id) {
        categoryRepository.delete(getById(id));
    }

    private boolean used(Long id) {
        return em.createQuery("select count(p) from Product p where p.category.id = :id", Long.class).setParameter("id", id).getSingleResult() > 0
                || em.createQuery("select count(i) from Ingredient i where i.category.id = :id", Long.class).setParameter("id", id).getSingleResult() > 0;
    }
}