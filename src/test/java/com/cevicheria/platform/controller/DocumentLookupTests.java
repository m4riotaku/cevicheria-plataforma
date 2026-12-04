package com.cevicheria.platform.controller;

import com.cevicheria.platform.service.impl.BillingSupport;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class DocumentLookupTests {
    private final RestClient.Builder client = RestClient.builder().baseUrl("https://example.test/api/v1");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(client).build();
    private final BillingSupport guard = mock(BillingSupport.class);
    private final DocumentLookupController controller = new DocumentLookupController(guard, "test", client.build());

    @Test void dni() {
        server.expect(requestTo("https://example.test/api/v1/dni/12345678?token=test")).andRespond(withSuccess(
                "{\"dni\":\"12345678\",\"nombres\":\"Ana\",\"apellidoPaterno\":\"Perez\",\"apellidoMaterno\":\"Rios\"}", MediaType.APPLICATION_JSON));
        assertEquals("Ana Perez Rios", controller.lookup(1L, 2L, "DNI", "12345678").name());
        verify(guard).write(1L, 2L, "FACTURAR");
        server.verify();
    }

    @Test void ruc() {
        server.expect(requestTo("https://example.test/api/v1/ruc/20123456786?token=test")).andRespond(withSuccess(
                "{\"ruc\":\"20123456786\",\"razonSocial\":\"Empresa SAC\",\"direccion\":\"Jr. Lima 10\"}", MediaType.APPLICATION_JSON));
        var buyer = controller.lookup(1L, 2L, "RUC", "20123456786");
        assertEquals("Empresa SAC", buyer.name());
        assertEquals("Jr. Lima 10", buyer.address());
    }

    @Test void missingDocument() {
        server.expect(requestTo("https://example.test/api/v1/dni/12345678?token=test")).andRespond(withSuccess("{\"success\":false}", MediaType.APPLICATION_JSON));
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> controller.lookup(1L, 2L, "DNI", "12345678")).getStatusCode().value());
    }
}
