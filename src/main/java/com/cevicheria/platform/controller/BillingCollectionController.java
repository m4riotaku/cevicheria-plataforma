package com.cevicheria.platform.controller;

import com.cevicheria.platform.dto.CollectionRequest;
import com.cevicheria.platform.dto.CollectionView;
import com.cevicheria.platform.service.impl.BillingCollectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/billing")
public class BillingCollectionController {

    private final BillingCollectionService service;

    /** Cobra una cuenta en un solo paso (pago verificado + movimiento + aplicación). */
    @PostMapping("/collections")
    @ResponseStatus(HttpStatus.CREATED)
    public CollectionView collect(@RequestBody CollectionRequest request) {
        return service.collect(request);
    }
}
