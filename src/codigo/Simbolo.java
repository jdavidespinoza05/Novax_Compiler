package codigo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Simbolo {
    
    private final String nombre;
    private final String categoria;
    private TipoDato tipo;
    private final int linea;
    private boolean constante;
    private final String ambito;
    private final List<TipoDato> parametros = new ArrayList<>();

    public Simbolo(String nombre, String categoria, TipoDato tipo, int linea) {
        this(nombre, categoria, tipo, linea, "global");
    }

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

    public void setTipo(TipoDato tipo) {
        this.tipo = tipo;
    }

    public int getLinea() {
        return linea;
    }

    public boolean isConstante() {
        return constante;
    }

    public void setConstante(boolean constante) {
        this.constante = constante;
    }

    public String getAmbito() {
        return ambito;
    }

    public void agregarParametro(TipoDato tipo) {
        parametros.add(tipo);
    }

    public List<TipoDato> getParametros() {
        return Collections.unmodifiableList(parametros);
    }
}
