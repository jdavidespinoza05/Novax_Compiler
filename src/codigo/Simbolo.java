package codigo;

public class Simbolo {
    
    private final String nombre;
    private final String categoria;
    private TipoDato tipo;
    private final int linea;
    private boolean constante;

    public Simbolo(String nombre, String categoria, TipoDato tipo, int linea) {
        this.nombre = nombre;
        this.categoria = categoria;
        this.tipo = tipo;
        this.linea = linea;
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
}
