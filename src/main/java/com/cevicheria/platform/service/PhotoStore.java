package com.cevicheria.platform.service;

import com.cevicheria.platform.handlerException.BadRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.regex.Pattern;

/** Fotos de platos en una carpeta del servidor, fuera del código para que sobrevivan a cada despliegue. */
@Component
public class PhotoStore {
    public static final String PATH = "/menu/photos/";
    static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final Pattern NAME = Pattern.compile("[0-9a-f-]{36}\\.(jpg|png|webp)");
    private final Path folder;

    public PhotoStore(@Value("${PHOTOS_DIR:${user.home}/cevichavo-fotos}") String folder) {
        this.folder = Path.of(folder).toAbsolutePath().normalize();
    }

    /** Guarda la imagen y devuelve la dirección que se registra en el plato. */
    public String save(InputStream input) {
        try {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new BadRequestException("La foto no puede pesar más de 2 MB");
            String name = UUID.randomUUID() + "." + extension(bytes);
            Files.createDirectories(folder);
            Files.write(folder.resolve(name), bytes);
            return PATH + name;
        } catch (IOException ex) {
            throw new UncheckedIOException("No se pudo guardar la foto en " + folder, ex);
        }
    }

    /** Archivo de la foto, o null si el nombre no es válido o ya no existe. */
    public Path find(String name) {
        if (name == null || !NAME.matcher(name).matches()) return null;
        Path file = folder.resolve(name);
        return Files.isRegularFile(file) ? file : null;
    }

    public static boolean owns(String url) {
        return url != null && url.startsWith(PATH) && NAME.matcher(url.substring(PATH.length())).matches();
    }

    public void delete(String url) {
        if (!owns(url)) return;
        try {
            Files.deleteIfExists(folder.resolve(url.substring(PATH.length())));
        } catch (IOException ex) {
            org.slf4j.LoggerFactory.getLogger(PhotoStore.class).warn("No se pudo borrar la foto {}", url, ex);
        }
    }

    /** El tipo se decide por el contenido, no por el nombre ni por lo que declare el navegador. */
    private static String extension(byte[] b) {
        if (b.length > 12) {
            if ((b[0] & 0xff) == 0xff && (b[1] & 0xff) == 0xd8 && (b[2] & 0xff) == 0xff) return "jpg";
            if ((b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "png";
            if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "webp";
        }
        throw new BadRequestException("Sube una foto JPG, PNG o WebP");
    }
}
