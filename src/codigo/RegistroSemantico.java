package codigo;

public class RegistroSemantico {
    
    private final TipoDato tipo;
    private final String direccion;
    private final String codigo;
    private final boolean constante;
    private final Object valor;
    private String clase = "RS_DO";
    private String etiquetaSalida;
    private String etiquetaPrueba;
    private String etiquetaActualizacion;

    public RegistroSemantico(TipoDato tipo, String direccion) {
        this(tipo, direccion, "", false, null);
    }

    public RegistroSemantico(TipoDato tipo, String direccion, String codigo) {
        this(tipo, direccion, codigo, false, null);
    }

    public RegistroSemantico(TipoDato tipo, String direccion, String codigo,
            boolean constante, Object valor) {
        this.tipo = tipo;
        this.direccion = direccion;
        this.codigo = codigo;
        this.constante = constante;
        this.valor = valor;
    }

    public static RegistroSemantico registro(String clase, TipoDato tipo, String nombre) {
        RegistroSemantico registro = new RegistroSemantico(tipo, nombre);
        registro.clase = clase;
        return registro;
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

    public boolean esConstante() {
        return constante;
    }

    public Object getValor() {
        return valor;
    }

    public String getClase() {
        return clase;
    }

    public String getEtiquetaSalida() {
        return etiquetaSalida;
    }

    public void setEtiquetaSalida(String etiquetaSalida) {
        this.etiquetaSalida = etiquetaSalida;
    }

    public String getEtiquetaPrueba() {
        return etiquetaPrueba;
    }

    public void setEtiquetaPrueba(String etiquetaPrueba) {
        this.etiquetaPrueba = etiquetaPrueba;
    }

    public String getEtiquetaActualizacion() {
        return etiquetaActualizacion;
    }

    public void setEtiquetaActualizacion(String etiquetaActualizacion) {
        this.etiquetaActualizacion = etiquetaActualizacion;
    }

    public boolean esBooleano() {
        return tipo == TipoDato.BOOLEANO;
    }
}
