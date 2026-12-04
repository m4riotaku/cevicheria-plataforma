package com.cevicheria.platform.controller;

import java.util.List;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.cevicheria.platform.model.Customer;
import com.cevicheria.platform.service.CustomerService;

import lombok.RequiredArgsConstructor;

@RestController 
@RequestMapping("/customers")
@RequiredArgsConstructor
public class CustomerController {

    private final CustomerService customerService;

    @GetMapping
    public List<Customer> getAllCustomers(@RequestParam Long businessId) {
        return own(customerService.getAllCustomers(), businessId);
    }

    @GetMapping("/{id}")
    public Customer getCustomerById(@PathVariable Long id) {
        return customerService.getCustomerById(id);
    }

    @GetMapping("/filter/document")
    public List<Customer> getCustomersByDocumentNumber(@RequestParam Long businessId, @RequestParam String documentNumber) {
        return own(customerService.getCustomersByDocumentNumber(documentNumber), businessId);
    }

    @GetMapping("/filter/phone")
    public List<Customer> getCustomersByPhone(@RequestParam Long businessId, @RequestParam String phone) {
        return own(customerService.getCustomersByPhone(phone), businessId);
    }

    @GetMapping("/filter/email")
    public List<Customer> getCustomersByEmail(@RequestParam Long businessId, @RequestParam String email) {
        return own(customerService.getCustomersByEmail(email), businessId);
    }

    @GetMapping("/filter/preferences")
    public List<Customer> getCustomersByPreferences(@RequestParam Long businessId, @RequestParam String preferences) {
        return own(customerService.getCustomersByPreferences(preferences), businessId);
    }

	@GetMapping("/search")
    public List<Customer> searchCustomers(
            @RequestParam Long businessId,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String documentType,
            @RequestParam(required = false) String documentNumber,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) Boolean active) {

        return own(customerService.searchCustomers(
                name,
                documentType,
                documentNumber,
                phone,
                email,
                active
        ), businessId);
    }

    @PostMapping
    public Customer saveCustomer(@RequestBody Customer customer) {
        return customerService.saveCustomer(customer);
    }

    @PutMapping("/{id}")
    public Customer updateCustomer(@PathVariable Long id, @RequestBody Customer customer) {
        return customerService.updateCustomer(id, customer);
    }

    @DeleteMapping("/{id}")
    public void deleteCustomerById(@PathVariable Long id) {
        customerService.deleteCustomerById(id);
    }

    /** Solo los clientes del negocio autorizado (el guardián ya verificó que el usuario pertenece a él). */
    private static List<Customer> own(List<Customer> list, Long businessId) {
        return list.stream()
                .filter(c -> c.getBusiness() != null && businessId.equals(c.getBusiness().getId()))
                .toList();
    }
}
