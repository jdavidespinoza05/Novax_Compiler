package codigo;

import java.util.ArrayList;
import java.util.List;

//Los simbolos son los datos que se guardan como tal en la
//tabla de simbolos, son los espacios de las celdas por asi decirlo.
//Contienen el identificador, el tipo de dato, su ambito, etc.

public class Simbolo {

    private final String nombre;
    //Para saber que es: variable, constante, arreglo, parametro o funcion
    private final String categoria;
    private TipoDato tipo;

    private final int linea;
    //Para saber donde esta: global, main, parametros de f, local de f
    private final String ambito;

    //Solo para funciones: tipos de los parametros, en orden
    private final List<TipoDato> parametros = new ArrayList<>();

    //Solo para arreglos: tipo de cada elemento y cantidad de elementos
    private TipoDato tipoElemento = TipoDato.DESCONOCIDO;
    private int tamano;

    //Solo para constantes: si el valor se conoce en compilacion se guarda
    //aqui para poder hacer constant folding cuando se usa la constante
    private boolean constante;
    private Object valor;

    //Nombre que tiene el simbolo dentro del codigo ensamblador (V_x, FN_f).
    //Es null si el simbolo no se traduce (por ejemplo, locales de funciones)
    private String etiqueta;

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

    public String getAmbito() {
        return ambito;
    }

    public List<TipoDato> getParametros() {
        return parametros;
    }

    public void agregarParametro(TipoDato tipo) {
        parametros.add(tipo);
    }

    public TipoDato getTipoElemento() {
        return tipoElemento;
    }

    public void setTipoElemento(TipoDato tipoElemento) {
        this.tipoElemento = tipoElemento;
    }

    public int getTamano() {
        return tamano;
    }

    public void setTamano(int tamano) {
        this.tamano = tamano;
    }

    public boolean esConstante() {
        return constante;
    }

    public void setConstante(boolean constante) {
        this.constante = constante;
    }

    public Object getValor() {
        return valor;
    }

    public void setValor(Object valor) {
        this.valor = valor;
    }

    public String getEtiqueta() {
        return etiqueta;
    }

    public void setEtiqueta(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public boolean esFuncion() {
        return "funcion".equals(categoria);
    }

    public boolean esArreglo() {
        return "arreglo".equals(categoria);
    }

}
