package codigo;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

//Escribe el codigo ensamblador generado en un archivo .asm
public class GenerarArchivoEnsamblador {

    //Archivo .asm con el mismo nombre y en la misma carpeta que el archivo fuente
    public static File archivoParaFuente(File archivoFuente) {

        String nombre = archivoFuente.getName();
        int punto = nombre.lastIndexOf('.');
        String base = punto > 0 ? nombre.substring(0, punto) : nombre;

        return new File(archivoFuente.getAbsoluteFile().getParentFile(), base + ".asm");

    }

    //Guarda la traduccion en el archivo destino. El ensamblador solo usa caracteres ASCII
    public Path generarArchivo(File destino, String traduccion) throws IOException {

        if (destino == null) {
            throw new IllegalArgumentException("Se requiere el archivo destino para guardar el codigo ensamblador");
        }

        Path salida = destino.toPath().toAbsolutePath();
        Files.write(salida, traduccion.getBytes(StandardCharsets.US_ASCII));
        return salida;

    }

}
