package com.cevicheria.platform.controller;

import com.cevicheria.platform.service.impl.BillingSupport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;

@RestController
@RequestMapping("/billing/document-lookup")
public class DocumentLookupController {
    private final BillingSupport guard;
    private final String token;
    private final RestClient client;

    @org.springframework.beans.factory.annotation.Autowired
    public DocumentLookupController(BillingSupport guard, @Value("${APISPERU_TOKEN:}") String token) {
        this(guard, token, providerClient());
    }

    DocumentLookupController(BillingSupport guard, String token, RestClient client) {
        this.guard = guard;
        this.token = token;
        this.client = client;
    }

    private static RestClient providerClient() {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(factory).baseUrl("https://dniruc.apisperu.com/api/v1").build();
    }

    record Buyer(String name, String address) {}

    @GetMapping
    public Buyer lookup(@RequestParam Long businessId, @RequestParam Long branchId, @RequestParam String type, @RequestParam String number) {
        guard.write(businessId, branchId, "FACTURAR");
        boolean dni = type.equals("DNI") && number.matches("[0-9]{8}");
        if (!dni && !(type.equals("RUC") && number.matches("[0-9]{11}"))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (token.isBlank()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        try {
            JsonNode data = client.get().uri("/{type}/{number}?token={token}", dni ? "dni" : "ruc", number, token).retrieve().body(JsonNode.class);
            if (data == null || !number.equals(data.path(dni ? "dni" : "ruc").asText(""))) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            String name = dni ? String.join(" ", data.path("nombres").asText(""), data.path("apellidoPaterno").asText(""), data.path("apellidoMaterno").asText("")).trim() : data.path("razonSocial").asText("");
            return new Buyer(name, dni ? "" : data.path("direccion").asText(""));
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
    }
}
