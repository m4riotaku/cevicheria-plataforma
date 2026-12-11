package com.cevicheria.platform.controller;

import com.cevicheria.platform.service.impl.BillingSupport;
import com.cevicheria.platform.service.impl.SalesTax;
import com.cevicheria.platform.util.AmazonZone;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;

/** Los permisos de /sales-tax/business los revisa TenantGuardInterceptor. */
@RestController
@RequiredArgsConstructor
public class SalesTaxController {
    private final SalesTax tax;
    private final BillingSupport guard;
    record TaxView(AmazonZone zone, BigDecimal smallRate, BigDecimal generalRate, Boolean small) {}
    record Size(boolean small) {}

    @GetMapping("/sales-tax/zone")
    public TaxView zone(@RequestParam String department, @RequestParam(defaultValue = "") String province,
                        @RequestParam(defaultValue = "") String district) {
        return view(AmazonZone.of(department, province, district), null);
    }

    @GetMapping("/sales-tax/business")
    @Transactional(readOnly = true)
    public TaxView business(@RequestParam Long businessId) {
        return view(tax.zone(businessId), tax.small(businessId));
    }

    @PutMapping("/sales-tax/business")
    @Transactional
    public TaxView change(@RequestParam Long businessId, @RequestBody Size size) {
        tax.declareSmall(guard.business(businessId), size.small());
        return business(businessId);
    }

    private static TaxView view(AmazonZone zone, Boolean small) {
        return new TaxView(zone, SalesTax.smallRate(SalesTax.today()), SalesTax.generalRate(), small);
    }
}
