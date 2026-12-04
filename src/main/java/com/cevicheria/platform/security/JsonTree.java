package com.cevicheria.platform.security;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lector JSON mínimo para que el guardián vea el cuerpo exactamente como lo verá Jackson:
 * interpreta escapes (incluido unicode), no depende del orden de las propiedades y rechaza
 * claves repetidas (que permitirían autorizar un valor y persistir otro).
 * Devuelve Map, List, String, BigDecimal, Boolean o null.
 */
final class JsonTree
{
    static final class Invalid extends RuntimeException
    {
        Invalid(String message) { super(message); }
    }

    private static final int MAX_DEPTH = 64;

    private final String s;
    private int i;

    private JsonTree(String s) { this.s = s; }

    static Object parse(String text)
    {
        JsonTree p = new JsonTree(text);
        p.ws();
        Object value = p.value(0);
        p.ws();
        if (p.i != p.s.length()) throw new Invalid("Contenido después del JSON");
        return value;
    }

    private Object value(int depth)
    {
        if (depth > MAX_DEPTH) throw new Invalid("JSON demasiado anidado");
        if (i >= s.length()) throw new Invalid("JSON incompleto");
        char c = s.charAt(i);
        if (c == '{') return object(depth);
        if (c == '[') return array(depth);
        if (c == '"') return string();
        if (c == 't') return literal("true", Boolean.TRUE);
        if (c == 'f') return literal("false", Boolean.FALSE);
        if (c == 'n') return literal("null", null);
        if (c == '-' || (c >= '0' && c <= '9')) return number();
        throw new Invalid("Carácter inesperado");
    }

    private Map<String, Object> object(int depth)
    {
        Map<String, Object> map = new LinkedHashMap<>();
        i++;
        ws();
        if (peek() == '}') { i++; return map; }
        while (true)
        {
            ws();
            if (peek() != '"') throw new Invalid("Se esperaba una clave");
            String key = string();
            ws();
            if (peek() != ':') throw new Invalid("Se esperaba ':'");
            i++;
            ws();
            Object v = value(depth + 1);
            if (map.containsKey(key)) throw new Invalid("Clave repetida: " + key);
            map.put(key, v);
            ws();
            char c = peek();
            i++;
            if (c == '}') return map;
            if (c != ',') throw new Invalid("Se esperaba ',' o '}'");
        }
    }

    private List<Object> array(int depth)
    {
        List<Object> list = new ArrayList<>();
        i++;
        ws();
        if (peek() == ']') { i++; return list; }
        while (true)
        {
            ws();
            list.add(value(depth + 1));
            ws();
            char c = peek();
            i++;
            if (c == ']') return list;
            if (c != ',') throw new Invalid("Se esperaba ',' o ']'");
        }
    }

    private String string()
    {
        StringBuilder out = new StringBuilder();
        i++;
        while (true)
        {
            if (i >= s.length()) throw new Invalid("Texto sin cerrar");
            char c = s.charAt(i++);
            if (c == '"') return out.toString();
            if (c == '\\')
            {
                if (i >= s.length()) throw new Invalid("Escape incompleto");
                char e = s.charAt(i++);
                switch (e)
                {
                    case '"': out.append('"'); break;
                    case '\\': out.append('\\'); break;
                    case '/': out.append('/'); break;
                    case 'b': out.append('\b'); break;
                    case 'f': out.append('\f'); break;
                    case 'n': out.append('\n'); break;
                    case 'r': out.append('\r'); break;
                    case 't': out.append('\t'); break;
                    case 'u':
                        if (i + 4 > s.length()) throw new Invalid("Escape unicode incompleto");
                        try { out.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); }
                        catch (NumberFormatException ex) { throw new Invalid("Escape unicode no válido"); }
                        i += 4;
                        break;
                    default: throw new Invalid("Escape no válido");
                }
            }
            else
            {
                if (c < 0x20) throw new Invalid("Carácter de control en texto");
                out.append(c);
            }
        }
    }

    private BigDecimal number()
    {
        int start = i;
        if (peek() == '-') i++;
        while (i < s.length() && "0123456789.eE+-".indexOf(s.charAt(i)) >= 0) i++;
        try { return new BigDecimal(s.substring(start, i)); }
        catch (NumberFormatException ex) { throw new Invalid("Número no válido"); }
    }

    private Object literal(String word, Object value)
    {
        if (!s.startsWith(word, i)) throw new Invalid("Literal no válido");
        i += word.length();
        return value;
    }

    private char peek()
    {
        if (i >= s.length()) throw new Invalid("JSON incompleto");
        return s.charAt(i);
    }

    private void ws()
    {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
    }
}
