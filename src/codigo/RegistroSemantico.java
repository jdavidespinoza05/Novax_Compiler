package codigo;

public class RegistroSemantico {
    
    private final TipoDato tipo;
    private final String direccion;
    private final String codigo;

    public RegistroSemantico(TipoDato tipo, String direccion) {
        this(tipo, direccion, "");
    }

    public RegistroSemantico(TipoDato tipo, String direccion, String codigo) {
        this.tipo = tipo;
        this.direccion = direccion;
        this.codigo = codigo;
    }

    public TipoDato getTipo() {
        return tipo;
    }

    public String getDireccion() {
        return direccion;
    }

    public String getCodigo() {
        return codigo;
    }

    public boolean esBooleano() {
        return tipo == TipoDato.BOOLEANO;
    }
}
