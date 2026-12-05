package codigo;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class GenerarArchivoEnsamblador {

    public Path generarArchivo(File archivoFuente, String traduccion) throws IOException {

        if (archivoFuente == null) {
            //Cambiar el mensaje y la forma que se envia?
            throw new IllegalArgumentException("Se requiere el archivo fuente para determinar la salida");
        }

        String nombre = archivoFuente.getName();
        int punto = nombre.lastIndexOf('.');

        String base = punto > 0 ? nombre.substring(0, punto) : nombre;

        Path directorio = archivoFuente.toPath().toAbsolutePath().getParent();
        Path salida = directorio.resolve(base + ".asm");
        
        Files.write(salida, traduccion.getBytes(StandardCharsets.UTF_8));

        return salida;

    }

}