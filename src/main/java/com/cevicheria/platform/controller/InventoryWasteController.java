package com.cevicheria.platform.controller;

import com.cevicheria.platform.dto.WasteRequest;
import com.cevicheria.platform.dto.WasteResponse;
import com.cevicheria.platform.service.InventoryOperationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/inventory-waste")
@RequiredArgsConstructor
public class InventoryWasteController {

    private final InventoryOperationService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WasteResponse register(@RequestBody WasteRequest request) {
        return service.registerWaste(request);
    }
}
