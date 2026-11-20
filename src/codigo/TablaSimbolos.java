package codigo;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

public class TablaSimbolos {

    private final Deque<Map<String, Simbolo>> alcances = new ArrayDeque<>();

    public void iniciar() {
        alcances.clear();
        entrarAlcance();
    }

    public void entrarAlcance() {
        alcances.push(new HashMap<>());
    }

    public void salirAlcance() {

        if (alcances.size() > 1) {
            alcances.pop();
        }
        
    }

    public boolean declarar(Simbolo simbolo) {

        if (alcances.isEmpty()) {
            iniciar();
        }

        Map<String, Simbolo> alcanceActual = alcances.peek();
        if (alcanceActual.containsKey(simbolo.getNombre())) {
            return false;
        }

        alcanceActual.put(simbolo.getNombre(), simbolo);
        return true;

    }

    public boolean declararGlobal(Simbolo simbolo) {

        if (alcances.isEmpty()) {
            iniciar();
        }

        Map<String, Simbolo> global = alcances.peekLast();
        if (global.containsKey(simbolo.getNombre())) {
            return false;
        }

        global.put(simbolo.getNombre(), simbolo);
        return true;

    }

    public Simbolo buscar(String nombre) {

        for (Map<String, Simbolo> alcance : alcances) {
            Simbolo simbolo = alcance.get(nombre);
            if (simbolo != null) {
                return simbolo;
            }
        }

        return null;

    }

    public Simbolo buscarLocal(String nombre) {

        if (alcances.isEmpty()) {
            return null;
        }

        return alcances.peek().get(nombre);

    }

    public boolean estaEnAlcanceGlobal() {
        return alcances.size() == 1;
    }
}
