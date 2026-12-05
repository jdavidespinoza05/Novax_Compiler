package codigo;

//Registro semantico (RS). Es lo que se guarda en la pila semantica.
//
//Clases de RS que se usan:
//  RS_DO        Data Object: un valor de una expresion. Puede ser una constante
//               conocida en compilacion (2, true, "hola"), una variable o un temporal
//  RS_Tipo      el tipo de una declaracion (recuerda_tipo)
//  RS_ID        el nombre de una declaracion (recuerda_id)
//  RS_Operador  el operador de una expresion binaria (recuerda_operador)
//  RS_IF        etiquetas de un if (start_if)
//  RS_WHILE     etiquetas de un while (start_while)
//  RS_FOR       etiquetas de un for y el codigo de su actualizacion (start_for)
public class RegistroSemantico {

    private String clase = "RS_DO";
    private TipoDato tipo;

    //Para RS_DO: donde esta el valor dentro del ensamblador (V_x, T_3, ...).
    //Para RS_ID y RS_Operador: el nombre del identificador o el operador
    private String direccion;

    //Para RS_DO: si es true el valor se conoce en compilacion (constant folding)
    private boolean conocido;
    private Object valor;

    //Para RS_DO que son variables: el simbolo de la tabla (para saber si es
    //constante, si es arreglo, etc). Si el RS es un elemento de arreglo (a[i])
    //'indice' es el RS_DO del indice
    private Simbolo simbolo;
    private RegistroSemantico indice;

    //Para RS_IF, RS_WHILE y RS_FOR
    private String exit_label;
    private String test_label;
    private String labelActualizado;
    private boolean tieneElse;
    private String codigoActualizacion = "";
    private boolean capturando;

    //Linea del codigo fuente donde aparece (para los mensajes de error)
    private int linea;

    private RegistroSemantico() {
    }

    //RS_DO de una constante conocida en compilacion: 2, 3.5, true, "hola"
    public static RegistroSemantico constante(TipoDato tipo, Object valor) {

        RegistroSemantico registro = new RegistroSemantico();
        registro.tipo = tipo;
        registro.conocido = true;
        registro.valor = valor;
        return registro;

    }

    //RS_DO de un valor que solo se conoce en ejecucion: una variable o un temporal
    public static RegistroSemantico direccion(TipoDato tipo, String direccion) {

        RegistroSemantico registro = new RegistroSemantico();
        registro.tipo = tipo;
        registro.direccion = direccion;
        return registro;

    }

    //RS_DO de algo que tuvo un error semantico. Las demas acciones lo ignoran
    //para no reportar errores en cascada
    public static RegistroSemantico desconocido() {
        return direccion(TipoDato.DESCONOCIDO, null);
    }

    //RS que no son Data Object (Tipo, Id, Operador, If, While, For)
    public static RegistroSemantico registro(String clase, TipoDato tipo, String nombre) {

        RegistroSemantico registro = new RegistroSemantico();
        registro.clase = clase;
        registro.tipo = tipo;
        registro.direccion = nombre;
        return registro;

    }

    public String getClase() {
        return clase;
    }

    public TipoDato getTipo() {
        return tipo;
    }

    public String getDireccion() {
        return direccion;
    }

    //Funcion que verifica si el compilador conoce el dato, true si se conoce
    //(como '2') o false si no se conoce (como 'x')
    public boolean esConocido() {
        return conocido;
    }

    public Object getValor() {
        return valor;
    }

    public boolean esDesconocido() {
        return tipo == TipoDato.DESCONOCIDO;
    }

    public Simbolo getSimbolo() {
        return simbolo;
    }

    public void setSimbolo(Simbolo simbolo) {
        this.simbolo = simbolo;
    }

    public RegistroSemantico getIndice() {
        return indice;
    }

    public void setIndice(RegistroSemantico indice) {
        this.indice = indice;
    }

    public String getExitLabel() {
        return exit_label;
    }

    public void setExitLabel(String exit_label) {
        this.exit_label = exit_label;
    }

    public String getTestLabel() {
        return test_label;
    }

    public void setTestLabel(String test_label) {
        this.test_label = test_label;
    }

    public String getLabelActualizado() {
        return labelActualizado;
    }

    public void setLabelActualizado(String labelActualizado) {
        this.labelActualizado = labelActualizado;
    }

    public boolean tieneElse() {
        return tieneElse;
    }

    public void setTieneElse(boolean tieneElse) {
        this.tieneElse = tieneElse;
    }

    public boolean estaCapturando() {
        return capturando;
    }

    public void setCapturando(boolean capturando) {
        this.capturando = capturando;
    }

    public int getLinea() {
        return linea;
    }

    public void setLinea(int linea) {
        this.linea = linea;
    }

    public String getCodigoActualizacion() {
        return codigoActualizacion;
    }

    public void setCodigoActualizacion(String codigoActualizacion) {
        this.codigoActualizacion = codigoActualizacion;
    }

}
