package com.cevicheria.platform.controller;

import com.cevicheria.platform.service.impl.BillingSupport;
import com.cevicheria.platform.util.PeruDocuments;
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
public class DocumentLookupController {
    private final BillingSupport guard;
    private final String token;
    private final RestClient client;

    @org.springframework.beans.factory.annotation.Autowired
    public DocumentLookupController(BillingSupport guard, @Value("${APISPERU_TOKEN:}") String token,
                                    @Value("${APISPERU_URL:https://dniruc.apisperu.com/api/v1}") String url) {
        this(guard, token, providerClient(url));
    }

    DocumentLookupController(BillingSupport guard, String token, RestClient client) {
        this.guard = guard;
        this.token = token;
        this.client = client;
    }

    private static RestClient providerClient(String url) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(factory).baseUrl(url).build();
    }

    record Buyer(String name, String address) {}
    record Person(String firstNames, String lastNames) {}
    record Company(String legalName, String tradeName, String address, String department, String province, String district,
                   String phone, String status, String condition) {}

    /** Datos de SUNAT para registrar una cevichería: solo la plataforma. */
    @GetMapping("/document-lookup/company")
    public Company company(@RequestParam String number) {
        guard.platform();
        if (!PeruDocuments.isValidRuc(number)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        JsonNode data = query("ruc", number);
        String department = text(data, "departamento"), province = text(data, "provincia"), district = text(data, "distrito");
        return new Company(text(data, "razonSocial"), text(data, "nombreComercial"), street(text(data, "direccion"), department, province, district),
                department, province, district, text(data.path("telefonos").path(0)), text(data, "estado"), text(data, "condicion"));
    }

    /** Nombres de quien se registra como empleado. */
    @GetMapping("/document-lookup/person")
    public Person person(@RequestParam Long businessId, @RequestParam String number) {
        guard.owner(businessId);
        if (!PeruDocuments.isValidDni(number)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        JsonNode data = query("dni", number);
        return new Person(text(data, "nombres"), (text(data, "apellidoPaterno") + " " + text(data, "apellidoMaterno")).trim());
    }

    @GetMapping("/billing/document-lookup")
    public Buyer lookup(@RequestParam Long businessId, @RequestParam Long branchId, @RequestParam String type, @RequestParam String number) {
        guard.write(businessId, branchId, "FACTURAR");
        boolean dni = type.equals("DNI") && number.matches("[0-9]{8}");
        if (!dni && !(type.equals("RUC") && number.matches("[0-9]{11}"))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        JsonNode data = query(dni ? "dni" : "ruc", number);
        String name = dni ? String.join(" ", text(data, "nombres"), text(data, "apellidoPaterno"), text(data, "apellidoMaterno")).trim() : text(data, "razonSocial");
        return new Buyer(name, dni ? "" : text(data, "direccion"));
    }

    private JsonNode query(String type, String number) {
        if (token.isBlank()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        try {
            JsonNode data = client.get().uri("/{type}/{number}?token={token}", type, number, token).retrieve().body(JsonNode.class);
            if (data == null || !number.equals(data.path(type).asText(""))) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            return data;
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
    }

    private static String text(JsonNode data, String field) {
        return text(data.path(field));
    }

    /** SUNAT pone un guion donde no tiene el dato. */
    private static String text(JsonNode value) {
        String text = value.asText("").trim().replaceAll(" +", " ");
        return text.matches("-*") ? "" : text;
    }

    /** SUNAT repite el departamento, la provincia y el distrito al final de la dirección. */
    private static String street(String address, String department, String province, String district) {
        String place = String.join("-", department, province, district).replaceAll(" *- *", "-");
        String compact = address.replaceAll(" +- +", "-");
        if (department.isEmpty() || !compact.endsWith(place)) return address;
        String street = compact.substring(0, compact.length() - place.length()).replaceAll("[ ,-]+$", "");
        return street.isEmpty() ? address : street;
    }
}
