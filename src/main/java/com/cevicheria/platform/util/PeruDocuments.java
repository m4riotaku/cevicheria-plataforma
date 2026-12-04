package com.cevicheria.platform.util;

import java.math.BigDecimal;

/** Reglas peruanas de identificación usadas en negocios y comprobantes. */
public final class PeruDocuments
{
    /** SUNAT: la boleta que supera este importe debe identificar al adquirente. */
    public static final BigDecimal BOLETA_ID_THRESHOLD = new BigDecimal("700.00");

    private static final int[] RUC_WEIGHTS = {5, 4, 3, 2, 7, 6, 5, 4, 3, 2};

    private PeruDocuments() {}

    /** RUC de 11 dígitos con prefijo válido y dígito verificador (módulo 11). */
    public static boolean isValidRuc(String value)
    {
        if (value == null) return false;
        String ruc = value.trim();
        if (!ruc.matches("(10|15|16|17|20)\\d{9}")) return false;
        int sum = 0;
        for (int i = 0; i < 10; i++) sum += RUC_WEIGHTS[i] * (ruc.charAt(i) - '0');
        int rest = 11 - (sum % 11);
        int check = rest == 10 ? 0 : rest == 11 ? 1 : rest;
        return check == ruc.charAt(10) - '0';
    }

    public static boolean isValidDni(String value)
    {
        return value != null && value.trim().matches("\\d{8}");
    }

    /** Carné de extranjería o pasaporte: 6 a 12 letras o números. */
    public static boolean isValidForeignId(String value)
    {
        return value != null && value.trim().matches("[A-Za-z0-9]{6,12}");
    }

    /** Normaliza el tipo de documento del cliente: DNI, RUC, CE o PASAPORTE; null si no es uno de ellos. */
    public static String normalizeType(String type)
    {
        if (type == null) return null;
        String t = type.trim().toUpperCase(java.util.Locale.ROOT);
        return switch (t)
        {
            case "DNI", "RUC", "CE", "PASAPORTE" -> t;
            case "CARNE", "CARNÉ", "CARNE DE EXTRANJERIA", "CARNÉ DE EXTRANJERÍA" -> "CE";
            default -> null;
        };
    }

    /** El número corresponde al tipo de documento indicado. */
    public static boolean matchesType(String type, String number)
    {
        String t = normalizeType(type);
        if (t == null || number == null) return false;
        return switch (t)
        {
            case "DNI" -> isValidDni(number);
            case "RUC" -> isValidRuc(number);
            default -> isValidForeignId(number);
        };
    }
}
