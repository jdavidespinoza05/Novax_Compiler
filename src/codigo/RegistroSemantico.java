package codigo;

public class RegistroSemantico {
    
    private final TipoDato tipo;
    private final String direccion;
    private final String codigo;
    private final boolean conocido;
    private final Object valor;

    private String clase = "RS_DO";
    private String exit_label;
    private String test_label;
    private String labelActualizado;

    //RS para algo que ya se conoce tipo e identificador (la direccion)
    //RS_DO.nombre "David" RS_DO.tipo string
    public RegistroSemantico(TipoDato tipo, String direccion) {
        this(tipo, direccion, "", false, null);
    }

    //RS cuando se conocen valores, como en ciclos o constant holding,
    //si se sabe el resultado de 2 + 2 lo guarda como 4 de tipo entero
    //para eso recibe 'codigo'
    public RegistroSemantico(TipoDato tipo, String direccion, String codigo, boolean constante, Object valor) {

        this.tipo = tipo;
        this.direccion = direccion;
        this.codigo = codigo;
        this.conocido = constante;
        this.valor = valor;

    }

    //Para los RS que se utilizan en ciclos/condiciones, cambia
    //la clase ya que no son RS_DO. Tambien sirve para otros RS
    //que no son Data Object (Tipo, Id, Operador, etc)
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

    public Object getValor() {
        return valor;
    }

    //Para saber si es RS_DO o alguno diferente (RS_FOR, RS_Operador,etc)
    public String getClase() {
        return clase;
    }

    //Funcion que verifica si el compilador conoce el dato, true si se conoce
    //(como '2') o false si no se conoce (como 'x')
    public boolean esConocido() {
        return conocido;
    }

    public void setExitLabel(String exit_label) {
        this.exit_label = exit_label;
    }

    public void setTestLabel(String test_label) {
        this.test_label = test_label;
    }

    //Para actualizar RS que se usen en ciclos/condiciones
    public void setLabelActualizado(String labelActualizado) {
        this.labelActualizado = labelActualizado;
    }

    public boolean esBooleano() {
        return tipo == TipoDato.BOOLEANO;
    }

}