package codigo;

import java.util.ArrayList;
import java.util.List;

//Los simbolos son los datos que se guardan como tal en la
//tabla de simbolos, son los espacios de las celdas por asi decirlo
//Contendran el identificador, el tipo de dato, su ambito, etc

public class Simbolo {
    
    private final String nombre;
    private final String categoria; 
    //Para saber si es var, const, funcion o parametro (que es)
    private TipoDato tipo;
    private boolean constant;

    private final int linea;
    private final String ambito;
    //Para saber si es global o local/main (donde esta)

    private final List<TipoDato> parametros = new ArrayList<>();
    //En caso de ser funcion o parametros, 
    //saber que tipos de dato esperar en una operacion, etc

    public Simbolo(String nombre, String categoria, TipoDato tipo, int linea, String ambito) {
        
        this.nombre = nombre;
        this.categoria = categoria;
        this.tipo = tipo;
        this.linea = linea;
        this.ambito = ambito;

    }

    public String getNombre() {
        return nombre;
    }

    public String getCategoria() {
        return categoria;
    }

    public TipoDato getTipo() {
        return tipo;
    }

    public int getLinea() {
        return linea;
    }

    public String getAmbito() {
        return ambito;
    }

    public List<TipoDato> getParametros() {
        return parametros;
    }

    public void setTipo(TipoDato tipo) {
        this.tipo = tipo;
    }

    public void setConstante(boolean constant) {
        this.constant = constant;
    }

    public boolean esConstante() {
        return constant;
    }

    public void agregarParametro(TipoDato tipo) {
        parametros.add(tipo);
    }



}