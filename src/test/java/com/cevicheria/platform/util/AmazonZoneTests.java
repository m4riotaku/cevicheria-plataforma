package com.cevicheria.platform.util;

import org.junit.jupiter.api.Test;
import static com.cevicheria.platform.util.AmazonZone.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AmazonZoneTests {
    @Test
    void followsTheListOfTheLaw() {
        assertEquals(EXONERADO, AmazonZone.of(" san martin ", null, null));
        assertEquals(GRAVADO, AmazonZone.of("Lambayeque", "Chiclayo", "Chiclayo"));
        assertEquals(GRAVADO, AmazonZone.of("Cajamarca", "Cajamarca", "Cajamarca"));
        assertEquals(EXONERADO, AmazonZone.of("Cajamarca", "Jaén", null));
        assertEquals(EXONERADO, AmazonZone.of("Cajamarca", "Cutervo", "Pimpingos"));
        assertEquals(GRAVADO, AmazonZone.of("Cajamarca", "Cutervo", "Cutervo"));
        assertEquals(EXONERADO, AmazonZone.of("Pasco", "Oxapampa", "Villa Rica"));
        assertEquals(EXONERADO, AmazonZone.of("Cusco", "Paucartambo", "Kosñipata"));
        assertEquals(GRAVADO, AmazonZone.of("Cusco", "Cusco", "Wanchaq"));
        assertEquals(INCOMPLETO, AmazonZone.of("Cajamarca", " ", null));
        assertEquals(INCOMPLETO, AmazonZone.of("Puno", "Sandia", null));
        assertEquals(INCOMPLETO, AmazonZone.of(null, null, null));
    }
}
