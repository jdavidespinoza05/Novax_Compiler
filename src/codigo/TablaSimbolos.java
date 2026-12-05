package codigo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class TablaSimbolos {

    //Un alcance es un bloque donde se pueden declarar simbolos (global, el main,
    //los parametros de una funcion, el cuerpo de un if, etc). Los alcances se
    //apilan: al entrar a un bloque se crea uno nuevo y al salir se elimina.
    private static class Alcance {

        private final String nombre;
        private final Map<String, Simbolo> simbolos = new HashMap<>();

        private Alcance(String nombre) {
            this.nombre = nombre;
        }

    }

    private final Deque<Alcance> alcances = new ArrayDeque<>();

    //Lista de todos los simbolos declarados, en orden, para mostrar la tabla al final
    //(los alcances se eliminan al salir de los bloques, esta lista no)
    private final List<Simbolo> simbolos = new ArrayList<>();

    public void iniciar() {

        alcances.clear();
        simbolos.clear();
        entrarAlcance("global"); //Se inicia en ambito global

    }

    //Funcion que se usa al entrar en un bloque o ambito nuevo
    public void entrarAlcance(String nombre) {
        alcances.push(new Alcance(nombre));
    }

    public void salirAlcance() {

        if (alcances.size() > 1) {
            alcances.pop();
        }

    }

    //Regresa al alcance global. Se usa al iniciar una funcion o el main para
    //que un error sintactico que dejo un bloque abierto no afecte lo que sigue
    public void salirHastaGlobal() {

        while (alcances.size() > 1) {
            alcances.pop();
        }

    }

    //Agrega el simbolo al alcance actual. Retorna false si ya existia ahi
    public boolean declarar(Simbolo simbolo) {

        if (alcances.isEmpty()) {
            iniciar();
        }

        Alcance actual = alcances.peek();

        if (actual.simbolos.containsKey(simbolo.getNombre())) {
            return false;
        }

        actual.simbolos.put(simbolo.getNombre(), simbolo);
        simbolos.add(simbolo);
        return true;

    }

    //Agrega el simbolo al alcance global (se usa para las funciones)
    public boolean declararGlobal(Simbolo simbolo) {

        if (alcances.isEmpty()) {
            iniciar();
        }

        Alcance global = alcances.peekLast();

        if (global.simbolos.containsKey(simbolo.getNombre())) {
            return false;
        }

        global.simbolos.put(simbolo.getNombre(), simbolo);
        simbolos.add(simbolo);
        return true;

    }

    //Busca un simbolo desde el alcance actual hacia afuera (el mas cercano gana)
    public Simbolo buscar(String nombre) {

        for (Alcance alcance : alcances) {

            Simbolo simbolo = alcance.simbolos.get(nombre);

            if (simbolo != null) {
                return simbolo;
            }

        }

        return null;

    }

    //Busca solo en el alcance actual
    public Simbolo buscarLocal(String nombre) {
        return alcances.isEmpty() ? null : alcances.peek().simbolos.get(nombre);
    }

    //Busca solo en el alcance global (variables globales y funciones)
    public Simbolo buscarGlobal(String nombre) {
        return alcances.isEmpty() ? null : alcances.peekLast().simbolos.get(nombre);
    }

    //Busca en todos los alcances menos el global. Como las funciones no se anidan,
    //esos alcances son siempre de la misma funcion (o del main). Sirve para no
    //permitir que una variable local repita el nombre de un parametro o de otra
    //variable local visible (igual que en Java).
    public Simbolo buscarEnAlcancesLocales(String nombre) {

        Iterator<Alcance> iterador = alcances.iterator();

        while (iterador.hasNext()) {

            Alcance alcance = iterador.next();

            if (!iterador.hasNext()) {
                break; //El ultimo es el global
            }

            Simbolo simbolo = alcance.simbolos.get(nombre);

            if (simbolo != null) {
                return simbolo;
            }

        }

        return null;

    }

    public boolean estaEnAlcanceGlobal() {
        return alcances.size() == 1;
    }

    public String getAmbitoActual() {
        return alcances.isEmpty() ? "global" : alcances.peek().nombre;
    }

    //Funcion para mostrar la lista de simbolos de la tabla
    public List<Simbolo> getSimbolos() {
        return Collections.unmodifiableList(new ArrayList<>(simbolos));
    }

}
