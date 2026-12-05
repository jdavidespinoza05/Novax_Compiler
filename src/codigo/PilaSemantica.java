package codigo;

import java.util.ArrayDeque;
import java.util.Deque;

//Pila semantica de la traduccion dirigida por sintaxis. Las acciones semanticas
//empilan registros semanticos (RS_DO, RS_IF, RS_WHILE, ...) y otras acciones
//los sacan despues para validar y generar codigo.
public class PilaSemantica {

    //La lista que servira de pila para los RS, se usa Deque para evitar problemas de limite/posiciones
    private final Deque<RegistroSemantico> registros = new ArrayDeque<>();

    //Funcion que hace push a los registros semanticos
    public void hacerPush(RegistroSemantico registro) {
        registros.push(registro);
    }

    //Funcion que hace pop a los registros semanticos. Si la pila esta vacia
    //(solo pasa despues de un error sintactico) regresa un RS_DO desconocido
    //para que el analisis pueda continuar sin caerse
    public RegistroSemantico hacerPop() {

        if (registros.isEmpty()) {
            return RegistroSemantico.desconocido();
        }

        return registros.pop();

    }

    //Funcion que localiza el tope de la pila semantica (no lo elimina)
    public RegistroSemantico topePila() {
        return registros.peek();
    }

    //Busca, desde el tope hacia abajo, el RS mas cercano de alguna de las clases
    //indicadas. Se usa para break/continue (buscar el ciclo) y para el else (buscar el if)
    public RegistroSemantico buscar(String... clases) {

        for (RegistroSemantico registro : registros) {

            for (String clase : clases) {

                if (clase.equals(registro.getClase())) {
                    return registro;
                }

            }

        }

        return null;

    }

    //Saca registros hasta encontrar uno de la clase indicada y lo regresa.
    //Normalmente el que busca ya esta en el tope; si no, es porque un error
    //sintactico dejo registros de mas y asi la pila se vuelve a sincronizar
    public RegistroSemantico hacerPopHasta(String clase) {

        if (buscar(clase) == null) {
            return null;
        }

        while (!registros.isEmpty()) {

            RegistroSemantico registro = registros.pop();

            if (clase.equals(registro.getClase())) {
                return registro;
            }

        }

        return null;

    }

    public boolean estaVacia() {
        return registros.isEmpty();
    }

    public int tamano() {
        return registros.size();
    }

}
