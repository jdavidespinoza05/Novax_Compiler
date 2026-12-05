package codigo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Deque;
import java.util.Map;
import java.util.HashMap;

public class TablaSimbolos {

    //Los alcances sirven para separar los simbolos por alcance/ambito
    private final Deque<Map<String, Simbolo>> alcances = new ArrayDeque<>();
    private final Deque<String> nombresAlcance = new ArrayDeque<>();
    private final List<Simbolo> simbolos = new ArrayList<>();

    public void iniciar() {

        alcances.clear();
        nombresAlcance.clear();
        simbolos.clear();
        entrarAlcance("global"); //Se inicia en ambito global

    }

    public void entrarAlcance() {
        entrarAlcance("local");
    }

    //Funcion que se usa al entrar en un bloque o ambito nuevo
    public void entrarAlcance(String nombre) {

        alcances.push(new HashMap<>());
        nombresAlcance.push(nombre);

    }

    public void salirAlcance() {

        if (alcances.size() > 1) {
            alcances.pop();
            nombresAlcance.pop();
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
        simbolos.add(simbolo);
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
        simbolos.add(simbolo);
        return true;

    }

    //Busca los simbolos de toda la tabla, busca uno especifico
    public Simbolo buscar(String nombre) {

        for (Map<String, Simbolo> alcance : alcances) {
            Simbolo simbolo = alcance.get(nombre);
            if (simbolo != null) {
                return simbolo;
            }
        }
        return null;

    }

    //Para verificar que existe en el ambito actual
    public Simbolo buscarLocal(String nombre) {

        if (alcances.isEmpty()) {
            return null;
        }
        return alcances.peek().get(nombre);

    }

    //Para verificar si una funcion existe
    public Simbolo buscarGlobal(String nombre) {
        return alcances.isEmpty() ? null : alcances.peekLast().get(nombre);
    }

    public boolean estaEnAlcanceGlobal() {
        return alcances.size() == 1;
    }

    public String getAmbitoActual() {
        return nombresAlcance.isEmpty() ? "global" : nombresAlcance.peek();
    }

    //Funcion para mostrar la lista de simbolos de la tabla
    public List<Simbolo> getSimbolos() {
        return Collections.unmodifiableList(new ArrayList<>(simbolos));
    }

}