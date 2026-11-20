package codigo;

import java.util.ArrayDeque;
import java.util.Deque;

public class PilaSemantica {
    
    private final Deque<RegistroSemantico> registros = new ArrayDeque<>();

    public void apilar(RegistroSemantico registro) {
        registros.push(registro);
    }

    public RegistroSemantico desapilar() {
        return registros.isEmpty() ? null : registros.pop();
    }

    public RegistroSemantico cima() {
        return registros.peek();
    }

    public void limpiar() {
        registros.clear();
    }

    public int tamano() {
        return registros.size();
    }
}
