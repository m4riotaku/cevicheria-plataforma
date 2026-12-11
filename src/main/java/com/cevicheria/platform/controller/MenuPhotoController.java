package com.cevicheria.platform.controller;

import com.cevicheria.platform.service.PhotoStore;
import com.cevicheria.platform.service.impl.BillingSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/menu/photos")
public class MenuPhotoController {
    private final PhotoStore photos;
    private final BillingSupport guard;
    record Photo(String url) {}

    /** El cuerpo es la imagen. La dirección devuelta se guarda luego en el plato. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Photo upload(@RequestParam Long businessId, @RequestParam Long branchId, InputStream body) {
        guard.write(businessId, branchId, "CONFIGURAR");
        return new Photo(photos.save(body));
    }

    /** Pública, porque una etiqueta de imagen no envía la sesión. El nombre es aleatorio y no cambia de contenido. */
    @GetMapping("/{name}")
    public ResponseEntity<Resource> get(@PathVariable String name) throws IOException {
        var file = photos.find(name);
        if (file == null) return ResponseEntity.notFound().build();
        var types = Map.of("jpg", MediaType.IMAGE_JPEG, "png", MediaType.IMAGE_PNG, "webp", MediaType.parseMediaType("image/webp"));
        return ResponseEntity.ok()
                .contentType(types.get(name.substring(name.lastIndexOf('.') + 1)))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .body(new FileSystemResource(file));
    }
}
