package com.cevicheria.platform.controller;

import com.cevicheria.platform.handlerException.BadRequestException;
import com.cevicheria.platform.model.Customer;
import com.cevicheria.platform.model.CustomerAddress;
import jakarta.persistence.EntityManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Búsqueda de clientes frecuentes de un negocio para la toma de pedidos (delivery y para llevar).
 *
 * <p>Devuelve solo los datos necesarios para atender: nombre, teléfono, documento, preferencias y la
 * dirección principal (principio de proporcionalidad de la Ley 29733). El acceso lo controla
 * {@code TenantGuardInterceptor}: hay que pertenecer al negocio con permiso de pedidos, cobro o facturación.</p>
 */
@RestController
@Transactional(readOnly = true)
public class CustomerLookupController
{
    public record CustomerLookup(Long id, String name, String phone, String documentType, String documentNumber,
                                 String preferences, String address, String addressReference, String district) {}

    private final EntityManager em;

    public CustomerLookupController(EntityManager em)
    {
        this.em = em;
    }

    @GetMapping("/customers/lookup")
    public List<CustomerLookup> lookup(@RequestParam Long businessId, @RequestParam(required = false) String q)
    {
        String term = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        if (term.length() > 60) throw new BadRequestException("La búsqueda es demasiado larga");
        String like = "%" + term.replace("\\", "").replace("%", "").replace("_", "") + "%";
        String jpql = term.isEmpty()
                ? "select c from Customer c where c.business.id = :business and c.active = true order by c.name"
                : "select c from Customer c where c.business.id = :business and c.active = true"
                + " and (lower(c.name) like :like or c.phone like :like or c.documentNumber like :like) order by c.name";
        var query = em.createQuery(jpql, Customer.class).setParameter("business", businessId).setMaxResults(8);
        if (!term.isEmpty()) query.setParameter("like", like);
        List<Customer> customers = query.getResultList();
        if (customers.isEmpty()) return List.of();

        Map<Long, CustomerAddress> addresses = new HashMap<>();
        em.createQuery("""
                        select a from CustomerAddress a
                        where a.business.id = :business and a.customer in :customers
                        order by a.isDefault desc, a.id
                        """, CustomerAddress.class)
                .setParameter("business", businessId)
                .setParameter("customers", customers)
                .getResultList()
                .forEach(a -> addresses.putIfAbsent(a.getCustomer().getId(), a));

        return customers.stream().<CustomerLookup>map(c -> {
            CustomerAddress a = addresses.get(c.getId());
            return new CustomerLookup(c.getId(), c.getName(), c.getPhone(), c.getDocumentType(), c.getDocumentNumber(),
                    c.getPreferences(), a == null ? null : a.getAddressLine(), a == null ? null : a.getReference(),
                    a == null ? null : a.getDistrict());
        }).toList();
    }
}
