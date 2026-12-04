package com.cevicheria.platform.controller;

import com.cevicheria.platform.dto.PurchaseResponse;
import com.cevicheria.platform.dto.StockReceiptRequest;
import com.cevicheria.platform.service.impl.StockReceiptService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/inventory-receipts")
public class StockReceiptController {

    private final StockReceiptService service;

    /** Ingreso de mercadería en un solo paso (compra confirmada, stock, lotes y vencimientos). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseResponse receive(@RequestBody StockReceiptRequest request) {
        return service.receive(request);
    }
}
