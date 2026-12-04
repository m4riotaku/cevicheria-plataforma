package com.cevicheria.platform.util;

import com.cevicheria.platform.handlerException.BadRequestException;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Id;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Map;
import java.util.Set;

/**
 * Las entidades validan sus datos en los métodos {@code changeX(...)}. Al crear una entidad desde
 * JSON, Jackson asigna los campos directamente y esas reglas no se ejecutan. Este ayudante vuelve a
 * pasar cada campo por su {@code changeX} antes de guardar, así un alta valida igual que una edición.
 */
public final class EntityValidation {

    // Estados y fechas de auditoría tienen reglas de transición propias; no se re-aplican aquí.
    private static final Set<String> SKIP = Set.of("status", "createdAt", "updatedAt");

    private EntityValidation() {}

    /** Para altas: sin id propio y con todas las reglas de la entidad aplicadas. */
    public static <T> T forCreate(T entity) {
        if (entity == null) throw new BadRequestException("Faltan los datos del registro");
        for (Field f : fields(entity.getClass())) {
            if (f.isAnnotationPresent(Id.class)) {
                f.setAccessible(true);
                try {
                    if (f.get(entity) != null) throw new BadRequestException("Para crear un registro no se envía id");
                } catch (IllegalAccessException ignored) {
                    // sin acceso: el guardián ya rechaza ids en las altas
                }
            }
        }
        revalidate(entity);
        return entity;
    }

    public static void revalidate(Object entity) {
        for (Field f : fields(entity.getClass())) {
            if (Modifier.isStatic(f.getModifiers()) || f.isAnnotationPresent(Id.class)
                    || f.isAnnotationPresent(EmbeddedId.class) || SKIP.contains(f.getName())) continue;
            if (Collection.class.isAssignableFrom(f.getType()) || Map.class.isAssignableFrom(f.getType())) continue;
            Method setter = changer(entity.getClass(), f);
            if (setter == null) continue;
            try {
                f.setAccessible(true);
                Object value = f.get(entity);
                setter.setAccessible(true);
                setter.invoke(entity, value);
            } catch (InvocationTargetException ex) {
                Throwable cause = ex.getCause();
                if (cause instanceof RuntimeException runtime) throw runtime;
                throw new BadRequestException("Datos no válidos en " + f.getName());
            } catch (IllegalAccessException ignored) {
                // no se pudo invocar: se deja a las restricciones de la base
            }
        }
    }

    private static Method changer(Class<?> type, Field f) {
        String name = "change" + Character.toUpperCase(f.getName().charAt(0)) + f.getName().substring(1);
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == 1
                        && wrap(m.getParameterTypes()[0]).isAssignableFrom(wrap(f.getType()))) return m;
            }
        }
        return null;
    }

    private static java.util.List<Field> fields(Class<?> type) {
        java.util.List<Field> out = new java.util.ArrayList<>();
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass())
            out.addAll(java.util.Arrays.asList(c.getDeclaredFields()));
        return out;
    }

    private static Class<?> wrap(Class<?> c) {
        if (!c.isPrimitive()) return c;
        if (c == boolean.class) return Boolean.class;
        if (c == int.class) return Integer.class;
        if (c == long.class) return Long.class;
        if (c == double.class) return Double.class;
        if (c == float.class) return Float.class;
        if (c == short.class) return Short.class;
        if (c == byte.class) return Byte.class;
        return Character.class;
    }
}
