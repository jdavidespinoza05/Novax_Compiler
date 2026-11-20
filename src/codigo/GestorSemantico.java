package codigo;

import java.util.ArrayList;
import java.util.List;

public class GestorSemantico {

    private final TablaSimbolos tabla = new TablaSimbolos();
    private final PilaSemantica pila = new PilaSemantica();
    private final List<String> errores = new ArrayList<>();

    public GestorSemantico() {
        tabla.iniciar();
    }

    public TablaSimbolos getTabla() {
        return tabla;
    }

    public PilaSemantica getPila() {
        return pila;
    }

    public void entrarAlcance() {
        tabla.entrarAlcance();
    }

    public void salirAlcance() {
        tabla.salirAlcance();
    }

    public void declarar(String nombre, String categoria, TipoDato tipo, int linea) {
        
        Simbolo simbolo = new Simbolo(nombre, categoria, tipo, linea);
        
        if (!tabla.declarar(simbolo)) {
            agregarError(linea, "la " + categoria + " '" + nombre + "' ya fue declarada en este alcance");
        }

    }

    public void declararConstante(String nombre, TipoDato tipo, int linea) {
        
        Simbolo simbolo = new Simbolo(nombre, "constante", tipo, linea);
        simbolo.setConstante(true);
        
        if (!tabla.declarar(simbolo)) {
            agregarError(linea, "la constante '" + nombre + "' ya fue declarada en este alcance");
        }

    }

    public void declararGlobal(String nombre, String categoria, TipoDato tipo, int linea) {
        
        if (!tabla.declararGlobal(new Simbolo(nombre, categoria, tipo, linea))) {
            
            agregarError(linea, "la " + categoria + " '" + nombre + "' ya fue declarada en el alcance global");
        
        }

    }

    public RegistroSemantico resolver(String nombre, int linea) {

        Simbolo simbolo = tabla.buscar(nombre);

        if (simbolo == null) {
            agregarError(linea, "el identificador '" + nombre + "' no ha sido declarado");
            return new RegistroSemantico(TipoDato.DESCONOCIDO, nombre);
        }

        return new RegistroSemantico(simbolo.getTipo(), nombre);
    }

    public boolean validarAsignacion(RegistroSemantico destino, RegistroSemantico expresion, int linea) {
        
        if (destino.getTipo() == TipoDato.DESCONOCIDO
            || expresion.getTipo() == TipoDato.DESCONOCIDO) 
        {
            return false;
        }

        if (destino.getTipo() != expresion.getTipo()) {

            if (destino.getTipo() == TipoDato.FLOTANTE
                    && expresion.getTipo() == TipoDato.ENTERO) {
                return true;
            }

            agregarError(linea, "tipos incompatibles en asignacion: se esperaba "
                    + nombreTipo(destino.getTipo()) + " y se encontro "
                    + nombreTipo(expresion.getTipo()));
                    
            return false;
        }

        return true;
    }

    public TipoDato operar(TipoDato izquierdo, TipoDato derecho, String operador, int linea) {
        
        if (izquierdo == TipoDato.DESCONOCIDO || derecho == TipoDato.DESCONOCIDO) {
            return TipoDato.DESCONOCIDO;
        }

        if (operador.equals("or") || operador.equals("and")
        || operador.equals("==") || operador.equals("!=")
        || operador.equals("<") || operador.equals(">")
        || operador.equals("<=") || operador.equals(">=")) 
        {
            if (operador.equals("or") || operador.equals("and")) 
            {
                if (izquierdo == TipoDato.BOOLEANO && derecho == TipoDato.BOOLEANO) 
                {
                    return TipoDato.BOOLEANO;
                }
            } else if (izquierdo == derecho
                || (izquierdo == TipoDato.FLOTANTE && derecho == TipoDato.ENTERO)
                || (izquierdo == TipoDato.ENTERO && derecho == TipoDato.FLOTANTE)) 
            {
                return TipoDato.BOOLEANO;
            }

            agregarError(linea, "operacion '" + operador + "' no valida para "
                    + nombreTipo(izquierdo) + " y " + nombreTipo(derecho));
            return TipoDato.DESCONOCIDO;

        }

        if ((izquierdo == TipoDato.ENTERO || izquierdo == TipoDato.FLOTANTE)
                && (derecho == TipoDato.ENTERO || derecho == TipoDato.FLOTANTE)) {
            return izquierdo == TipoDato.FLOTANTE || derecho == TipoDato.FLOTANTE
                    ? TipoDato.FLOTANTE : TipoDato.ENTERO;
        }

        agregarError(linea, "operacion '" + operador + "' no valida para "
                + nombreTipo(izquierdo) + " y " + nombreTipo(derecho));
        return TipoDato.DESCONOCIDO;
    }

    public void empilar(RegistroSemantico registro) {
        pila.apilar(registro);
    }

    public void agregarError(int linea, String mensaje) {
        errores.add("Linea " + linea + ": " + mensaje);
    }

    public List<String> getErrores() {
        return new ArrayList<>(errores);
    }

    public static String nombreTipo(TipoDato tipo) {
        switch (tipo) {
            case ENTERO: return "int";
            case FLOTANTE: return "float";
            case BOOLEANO: return "bool";
            case CADENA: return "string";
            case ARREGLO: return "array";
            case VOID: return "void";
            default: return "desconocido";
        }
    }
}
