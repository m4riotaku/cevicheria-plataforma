package com.cevicheria.platform.util;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lugares exonerados del IGV: artículo 3.1 de la Ley 27037, con los cambios de las leyes 30399, 32576 y 32582.
 * En una provincia, el conjunto vacío significa que entra completa.
 */
public enum AmazonZone {
    EXONERADO, GRAVADO,
    /** Falta la provincia o el distrito para saberlo. */
    INCOMPLETO;

    private static final Set<String> WHOLE = Set.of("AMAZONAS", "LORETO", "MADRE DE DIOS", "SAN MARTIN", "UCAYALI");
    private static final Set<String> ALL = Set.of();
    private static final Map<String, Map<String, Set<String>>> PARTIAL = Map.ofEntries(
            Map.entry("AYACUCHO", Map.of(
                    "HUANTA", Set.of("SIVIA", "AYAHUANCO", "LLOCHEGUA", "CANAYRE"),
                    "LA MAR", Set.of("AYNA", "SAN MIGUEL", "SANTA ROSA", "SAMUGARI", "UNION PROGRESO", "ANCHIHUAY"))),
            Map.entry("CAJAMARCA", Map.of("JAEN", ALL, "SAN IGNACIO", ALL, "CUTERVO", ALL)),
            Map.entry("CUSCO", Map.of("LA CONVENCION", ALL, "CALCA", Set.of("YANATILE"), "PAUCARTAMBO", Set.of("KOSNIPATA"),
                    "QUISPICANCHI", Set.of("CAMANTI", "MARCAPATA"), "QUISPICANCHIS", Set.of("CAMANTI", "MARCAPATA"))),
            Map.entry("HUANUCO", Map.of("LEONCIO PRADO", ALL, "PUERTO INCA", ALL, "MARANON", ALL, "PACHITEA", ALL,
                    "HUAMALIES", Set.of("MONZON"),
                    "HUANUCO", Set.of("CHURUBAMBA", "SANTA MARIA DEL VALLE", "CHINCHAO", "HUANUCO", "AMARILIS"),
                    "AMBO", Set.of("CONCHAMARCA", "TOMAYQUICHUA", "AMBO"))),
            Map.entry("JUNIN", Map.of("CHANCHAMAYO", ALL, "SATIPO", ALL)),
            Map.entry("PASCO", Map.of("OXAPAMPA", ALL)),
            Map.entry("PUNO", Map.of(
                    "CARABAYA", Set.of("COAZA", "AYAPATA", "ITUATA", "OLLACHEA", "SAN GABAN"),
                    "SANDIA", Set.of("SAN JUAN DEL ORO", "LIMBANI", "YANAHUAYA", "PHARA", "ALTO INAMBARI", "SANDIA", "PATAMBUCO"))),
            Map.entry("HUANCAVELICA", Map.of("TAYACAJA", Set.of("HUACHOCOLPA", "LAMBRAS", "TINTAY PUNCU"))),
            Map.entry("LA LIBERTAD", Map.of("PATAZ", Set.of("ONGON"))),
            Map.entry("PIURA", Map.of("HUANCABAMBA", Set.of("CARMEN DE LA FRONTERA"))));

    public static AmazonZone of(String department, String province, String district) {
        String d = plain(department), p = plain(province), x = plain(district);
        if (d.isEmpty()) return INCOMPLETO;
        if (WHOLE.contains(d)) return EXONERADO;
        var provinces = PARTIAL.get(d);
        if (provinces == null) return GRAVADO;
        if (p.isEmpty()) return INCOMPLETO;
        var districts = provinces.get(p);
        if (districts == null) return GRAVADO;
        // El distrito de Cutervo es la única excepción dentro de una provincia completa (Ley 32582).
        if (p.equals("CUTERVO")) return x.isEmpty() ? INCOMPLETO : x.equals("CUTERVO") ? GRAVADO : EXONERADO;
        if (districts.isEmpty()) return EXONERADO;
        return x.isEmpty() ? INCOMPLETO : districts.contains(x) ? EXONERADO : GRAVADO;
    }

    private static String plain(String value) {
        return value == null ? "" : Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }
}
