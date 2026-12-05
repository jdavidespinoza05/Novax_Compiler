package codigo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

//Genera el codigo ensamblador 8086 (sintaxis TASM/MASM) para DOS.
//
//Las acciones semanticas del GestorSemantico llaman a esta clase cada vez que
//hay que traducir algo, y el codigo se va escribiendo en el orden en que el
//parser reduce las producciones (traduccion dirigida por sintaxis).
//
//Representacion de los datos en el 8086:
//  int     -> dw (16 bits con signo)
//  bool    -> dw (0 = false, 1 = true)
//  string  -> dw con la direccion (offset) de una cadena que termina en 0
//  float   -> dd (real de 32 bits). Se opera con el coprocesador 8087 (FPU)
//  array   -> n elementos dw o dd seguidos
//
//Las variables globales y las del main se guardan en el segmento de datos.
//Las funciones usan un marco de pila (BP): los parametros quedan en [bp+4],
//[bp+6], ... y las variables locales y temporales en [bp-2], [bp-4], ... Asi
//cada llamada tiene sus propias variables y la recursion funciona.
//Para llamar una funcion se empilan los argumentos de derecha a izquierda,
//se hace call y la funcion los saca con "ret n". El valor de retorno queda
//en AX (int, bool, string) o en ST0 del 8087 (float).
//
//Nombres que se usan dentro del ensamblador:
//  V_x   variables      FN_f  funciones      T_n / TF_n  temporales int / float
//  S_n   cadenas        K_n   constantes float   L_n  etiquetas   B_n  buffers de read
//  NX_   rutinas y datos de apoyo (imprimir, leer, etc.)
public class GeneradorCodigo {

    //Donde se esta escribiendo el codigo en este momento
    public enum Contexto {
        GLOBAL,   //declaraciones globales: lo que haya que calcular va al inicio del main
        FUNCION,  //cuerpo de una funcion
        MAIN      //codigo del main
    }

    private static class Buffer {
        private final StringBuilder texto = new StringBuilder();
        private int ultimaLinea = -1;
    }

    private final Buffer inicializacionGlobal = new Buffer();
    private final Buffer principal = new Buffer();

    //Funcion que se esta traduciendo y su marco de pila
    private Buffer cuerpoFuncion;
    private Simbolo funcionActual;
    private int tamanoMarco;
    private int desplazamientoParametros;
    private final List<String> descripcionParametros = new ArrayList<>();
    private final List<String> codigoFunciones = new ArrayList<>();
    private final Deque<Buffer> capturas = new ArrayDeque<>();
    private Contexto contexto = Contexto.GLOBAL;

    private final StringBuilder datosGlobales = new StringBuilder();
    private final StringBuilder datosMain = new StringBuilder();
    private final StringBuilder datosLiterales = new StringBuilder();
    private final StringBuilder datosTemporales = new StringBuilder();

    private final Map<String, String> cadenas = new HashMap<>();
    private final Map<String, String> flotantes = new HashMap<>();
    private final Set<String> etiquetasUsadas = new HashSet<>();

    private final Set<String> rutinas = new LinkedHashSet<>();
    private final Set<String> datosApoyo = new LinkedHashSet<>();
    private boolean usaFPU;

    private int contadorEtiquetas;
    private int contadorTemporales;
    private int contadorCadenas;
    private int contadorFlotantes;
    private int contadorBuffers;

    private String[] lineasFuente = new String[0];

    // ======================================================================
    //  Control de donde se escribe
    // ======================================================================

    public void setCodigoFuente(String codigo) {
        lineasFuente = codigo == null ? new String[0] : codigo.split("\\r?\\n", -1);
    }

    public void setContexto(Contexto contexto) {
        this.contexto = contexto;
    }

    public boolean enFuncion() {
        return contexto == Contexto.FUNCION;
    }

    private Buffer actual() {

        if (!capturas.isEmpty()) {
            return capturas.peek();
        }

        switch (contexto) {
            case MAIN: return principal;
            case FUNCION: return cuerpoFuncion != null ? cuerpoFuncion : inicializacionGlobal;
            default: return inicializacionGlobal;
        }

    }

    //A partir de aqui el codigo se guarda aparte (se usa para la actualizacion
    //del for, que se escribe en el fuente antes del cuerpo pero se ejecuta despues)
    public void iniciarCaptura() {
        capturas.push(new Buffer());
    }

    public String terminarCaptura() {
        return capturas.isEmpty() ? "" : capturas.pop().texto.toString();
    }

    public void emitirTexto(String texto) {
        actual().texto.append(texto);
    }

    private void instruccion(String texto) {
        actual().texto.append("    ").append(texto).append('\n');
    }

    public void ponerEtiqueta(String etiqueta) {
        actual().texto.append(etiqueta).append(":\n");
    }

    public void saltar(String etiqueta) {
        instruccion("jmp " + etiqueta);
    }

    //Escribe un comentario con la linea del fuente que se esta traduciendo
    public void marcarLinea(int linea) {

        Buffer buffer = actual();

        if (linea <= 0 || linea == buffer.ultimaLinea) {
            return;
        }

        buffer.ultimaLinea = linea;
        String fuente = linea <= lineasFuente.length ? lineasFuente[linea - 1].trim() : "";

        if (fuente.length() > 70) {
            fuente = fuente.substring(0, 70) + "...";
        }

        buffer.texto.append("; linea ").append(linea).append(": ").append(ascii(fuente)).append('\n');

    }

    // ======================================================================
    //  Nombres y datos
    // ======================================================================

    public String nuevaEtiqueta(String sufijo) {
        return "L" + (++contadorEtiquetas) + "_" + sufijo;
    }

    //Un temporal guarda el resultado de una operacion que no se pudo calcular en compilacion.
    //En el main es una variable del segmento de datos; en una funcion es un espacio del marco
    private String nuevoTemporal(TipoDato tipo) {

        boolean flotante = tipo == TipoDato.FLOTANTE;

        if (contexto == Contexto.FUNCION) {
            return reservarEnMarco(flotante ? 4 : 2);
        }

        String nombre = (flotante ? "TF_" : "T_") + (++contadorTemporales);
        datosTemporales.append(dato(nombre, flotante ? "dd 0.0" : "dw 0", null));
        return nombre;

    }

    //Reserva bytes en el marco de pila de la funcion actual y regresa su direccion (bp-n)
    private String reservarEnMarco(int bytes) {
        tamanoMarco += bytes;
        return "bp-" + tamanoMarco;
    }

    private static int tamano(TipoDato tipo) {
        return tipo == TipoDato.FLOTANTE ? 4 : 2;
    }

    //MASM no distingue mayusculas de minusculas, por eso se revisa en minuscula
    //que dos simbolos de NOVAX (x y X, o una variable que se repite en otro bloque)
    //no terminen con el mismo nombre en el ensamblador
    private String etiquetaUnica(String base) {

        String etiqueta = base;
        int numero = 2;

        while (!etiquetasUsadas.add(etiqueta.toLowerCase(Locale.ROOT))) {
            etiqueta = base + "_" + numero++;
        }

        return etiqueta;

    }

    public void declararVariable(Simbolo simbolo, Object valorInicial, String comentario) {

        if (contexto == Contexto.FUNCION) {
            simbolo.setEtiqueta(reservarEnMarco(tamano(simbolo.getTipo())));
            return;
        }

        String etiqueta = etiquetaUnica("V_" + simbolo.getNombre());
        simbolo.setEtiqueta(etiqueta);

        String definicion;

        switch (simbolo.getTipo()) {
            case FLOTANTE:
                definicion = "dd " + real(valorInicial == null ? 0.0 : ((Number) valorInicial).doubleValue());
                break;
            case CADENA:
                definicion = valorInicial == null ? "dw 0" : "dw offset " + literalCadena(String.valueOf(valorInicial));
                break;
            case BOOLEANO:
                definicion = "dw " + (Boolean.TRUE.equals(valorInicial) ? 1 : 0);
                break;
            default:
                definicion = "dw " + (valorInicial == null ? 0 : int16(((Number) valorInicial).longValue()));
                break;
        }

        (contexto == Contexto.MAIN ? datosMain : datosGlobales).append(dato(etiqueta, definicion, comentario));

    }

    public void declararArreglo(Simbolo simbolo, String comentario) {

        if (contexto == Contexto.FUNCION) {
            simbolo.setEtiqueta(reservarEnMarco(simbolo.getTamano() * tamano(simbolo.getTipoElemento())));
            return;
        }

        String etiqueta = etiquetaUnica("V_" + simbolo.getNombre());
        simbolo.setEtiqueta(etiqueta);

        String definicion = (simbolo.getTipoElemento() == TipoDato.FLOTANTE ? "dd " : "dw ")
                + simbolo.getTamano() + " dup(0)";

        (contexto == Contexto.MAIN ? datosMain : datosGlobales).append(dato(etiqueta, definicion, comentario));

    }

    //Pone en 0 todos los elementos de un arreglo del main o de una funcion
    //(los de una funcion estan en la pila y tendrian basura)
    public void limpiarArreglo(Simbolo arreglo) {

        String ciclo = nuevaEtiqueta("LIMPIAR");
        int palabras = arreglo.getTamano() * tamano(arreglo.getTipoElemento()) / 2;

        instruccion("xor si, si");
        instruccion("mov cx, " + palabras);
        ponerEtiqueta(ciclo);
        instruccion("mov word ptr [" + arreglo.getEtiqueta() + "+si], 0");
        instruccion("add si, 2");
        instruccion("loop " + ciclo);

    }

    // ======================================================================
    //  Funciones
    // ======================================================================

    public void iniciarFuncion(Simbolo funcion) {

        funcion.setEtiqueta(etiquetaUnica("FN_" + funcion.getNombre()));
        funcionActual = funcion;
        cuerpoFuncion = new Buffer();
        tamanoMarco = 0;
        desplazamientoParametros = 4; //[bp] = bp anterior, [bp+2] = direccion de retorno
        descripcionParametros.clear();
        contexto = Contexto.FUNCION;

    }

    //Los argumentos se empilan de derecha a izquierda, por eso el primer parametro
    //queda en [bp+4], el segundo despues de el, etc.
    public void declararParametro(Simbolo parametro) {

        parametro.setEtiqueta("bp+" + desplazamientoParametros);
        descripcionParametros.add(parametro.getNombre() + " = [bp+" + desplazamientoParametros + "]");
        desplazamientoParametros += tamano(parametro.getTipo());

    }

    public void finalizarFuncion() {

        if (funcionActual == null || cuerpoFuncion == null) {
            contexto = Contexto.GLOBAL;
            return;
        }

        String etiqueta = funcionActual.getEtiqueta();
        int bytesParametros = desplazamientoParametros - 4;
        StringBuilder codigo = new StringBuilder();

        codigo.append("; funcion ").append(ascii(firma(funcionActual))).append('\n');

        if (!descripcionParametros.isEmpty()) {
            codigo.append("; parametros: ").append(ascii(String.join(", ", descripcionParametros))).append('\n');
        }

        codigo.append(etiqueta).append(" proc\n");
        codigo.append("    push bp\n");
        codigo.append("    mov bp, sp\n");

        if (tamanoMarco > 0) {
            codigo.append("    sub sp, ").append(tamanoMarco).append("       ; variables locales y temporales\n");
        }

        codigo.append(cuerpoFuncion.texto);
        codigo.append(etiqueta).append("_FIN:\n");
        codigo.append("    mov sp, bp\n");
        codigo.append("    pop bp\n");
        codigo.append(bytesParametros > 0 ? "    ret " + bytesParametros + "\n" : "    ret\n");
        codigo.append(etiqueta).append(" endp\n");

        codigoFunciones.add(codigo.toString());
        funcionActual = null;
        cuerpoFuncion = null;
        contexto = Contexto.GLOBAL;

    }

    //return dentro de una funcion: deja el valor en AX (o en ST0 si es float) y salta al final
    public void retornar(RegistroSemantico valor) {

        if (funcionActual == null) {
            return;
        }

        if (valor != null) {

            if (funcionActual.getTipo() == TipoDato.FLOTANTE) {
                cargarFPU(valor);
            } else {
                cargarAX(valor);
            }

        }

        saltar(funcionActual.getEtiqueta() + "_FIN");

    }

    private static String firma(Simbolo funcion) {

        StringBuilder firma = new StringBuilder(funcion.getNombre()).append("(");

        for (int i = 0; i < funcion.getParametros().size(); i++) {
            firma.append(i > 0 ? ", " : "").append(GestorSemantico.nombreTipo(funcion.getParametros().get(i)));
        }

        return firma.append("): ").append(GestorSemantico.nombreTipo(funcion.getTipo())).toString();

    }

    //Cadena constante en el segmento de datos (termina en 0). Las repetidas se reutilizan
    private String literalCadena(String valor) {

        String existente = cadenas.get(valor);

        if (existente != null) {
            return existente;
        }

        String etiqueta = "S_" + (++contadorCadenas);
        cadenas.put(valor, etiqueta);
        datosLiterales.append(definicionCadena(etiqueta, valor));
        return etiqueta;

    }

    //Constante float en el segmento de datos (el 8087 no acepta valores inmediatos)
    private String literalFlotante(double valor) {

        String texto = real(valor);
        String existente = flotantes.get(texto);

        if (existente != null) {
            return existente;
        }

        String etiqueta = "K_" + (++contadorFlotantes);
        flotantes.put(texto, etiqueta);
        datosLiterales.append(dato(etiqueta, "dd " + texto, null));
        return etiqueta;

    }

    private String bufferLectura() {

        String etiqueta = "B_" + (++contadorBuffers);
        datosLiterales.append(dato(etiqueta, "db 81 dup(0)", "espacio para un read de string"));
        return etiqueta;

    }

    // ======================================================================
    //  Operandos
    // ======================================================================

    //Operando de 16 bits para mov/add/cmp: un valor inmediato o una variable en memoria
    private String operandoPalabra(RegistroSemantico registro) {

        if (registro.esConocido()) {

            Object valor = registro.getValor();

            switch (registro.getTipo()) {
                case BOOLEANO: return Boolean.TRUE.equals(valor) ? "1" : "0";
                case CADENA: return "offset " + literalCadena(String.valueOf(valor));
                default: return String.valueOf(int16(((Number) valor).longValue()));
            }

        }

        return "word ptr [" + direccionSegura(registro) + "]";

    }

    private static String direccionSegura(RegistroSemantico registro) {
        return registro.getDireccion() == null ? "NX_NULO" : registro.getDireccion();
    }

    private void cargarAX(RegistroSemantico registro) {
        instruccion("mov ax, " + operandoPalabra(registro));
    }

    //Pone el valor en el tope de la pila del 8087 (ST0). Si es int lo convierte con fild
    private void cargarFPU(RegistroSemantico registro) {

        usaFPU = true;

        if (registro.esConocido()) {
            instruccion("fld dword ptr [" + literalFlotante(((Number) registro.getValor()).doubleValue()) + "]");
        } else if (registro.getTipo() == TipoDato.FLOTANTE) {
            instruccion("fld dword ptr [" + direccionSegura(registro) + "]");
        } else {
            instruccion("fild word ptr [" + direccionSegura(registro) + "]");
        }

    }

    //Instruccion del 8087 con un operando en memoria (fadd, fsub, fmul, fdiv, fcomp).
    //Si el operando es int se usa la version para enteros (fiadd, fisub, ...)
    private void instruccionFPU(String operacion, RegistroSemantico registro) {

        if (registro.esConocido()) {
            instruccion(operacion + " dword ptr [" + literalFlotante(((Number) registro.getValor()).doubleValue()) + "]");
        } else if (registro.getTipo() == TipoDato.FLOTANTE) {
            instruccion(operacion + " dword ptr [" + direccionSegura(registro) + "]");
        } else {
            instruccion("fi" + operacion.substring(1) + " word ptr [" + direccionSegura(registro) + "]");
        }

    }

    //Despues de una comparacion del 8087 pasa sus banderas (C0, C2, C3) a las del CPU
    private void banderasFPU() {

        usarDato("NX_SW");
        instruccion("fstsw word ptr [NX_SW]");
        instruccion("fwait");
        instruccion("mov ax, word ptr [NX_SW]");
        instruccion("sahf");

    }

    //Direccion de memoria de una variable o de un elemento de arreglo (sin el tamano).
    //Para a[i] con i no constante deja el desplazamiento en SI (se usa SI y no BX
    //porque el 8086 no permite [bp+bx] para los arreglos locales de las funciones)
    private String direccion(RegistroSemantico destino) {

        RegistroSemantico indice = destino.getIndice();
        String base = direccionSegura(destino);

        if (indice == null) {
            return "[" + base + "]";
        }

        boolean flotante = destino.getTipo() == TipoDato.FLOTANTE;

        if (indice.esConocido() && indice.getValor() instanceof Number) {

            long desplazamiento = ((Number) indice.getValor()).longValue() * (flotante ? 4 : 2);
            return desplazamiento == 0 ? "[" + base + "]" : "[" + base + "+" + desplazamiento + "]";

        }

        instruccion("mov si, " + operandoPalabra(indice));
        instruccion("shl si, 1");

        if (flotante) {
            instruccion("shl si, 1");
        }

        return "[" + base + "+si]";

    }

    // ======================================================================
    //  Expresiones
    // ======================================================================

    public RegistroSemantico operacionBinaria(String operador, RegistroSemantico a, RegistroSemantico b, TipoDato tipo) {

        boolean hayFlotante = a.getTipo() == TipoDato.FLOTANTE || b.getTipo() == TipoDato.FLOTANTE;

        switch (operador) {

            case "+": case "-": case "*": case "/": case "%":
                return hayFlotante ? aritmeticaFlotante(operador, a, b) : aritmeticaEntera(operador, a, b);

            case "and": case "or":
                return logica(operador, a, b);

            case "==": case "!=":
                if (a.getTipo() == TipoDato.CADENA) {
                    return igualdadCadenas(operador, a, b);
                }
                return hayFlotante ? comparacionFlotante(operador, a, b) : comparacionEntera(operador, a, b);

            default:
                return hayFlotante ? comparacionFlotante(operador, a, b) : comparacionEntera(operador, a, b);

        }

    }

    private RegistroSemantico aritmeticaEntera(String operador, RegistroSemantico a, RegistroSemantico b) {

        String temporal = nuevoTemporal(TipoDato.ENTERO);
        cargarAX(a);

        switch (operador) {
            case "+":
                instruccion("add ax, " + operandoPalabra(b));
                break;
            case "-":
                instruccion("sub ax, " + operandoPalabra(b));
                break;
            case "*":
                instruccion("mov bx, " + operandoPalabra(b));
                instruccion("imul bx");
                break;
            default: // division y modulo
                instruccion("cwd");
                instruccion("mov bx, " + operandoPalabra(b));
                instruccion("idiv bx");
                if ("%".equals(operador)) {
                    instruccion("mov ax, dx");
                }
                break;
        }

        instruccion("mov word ptr [" + temporal + "], ax");
        return RegistroSemantico.direccion(TipoDato.ENTERO, temporal);

    }

    private RegistroSemantico aritmeticaFlotante(String operador, RegistroSemantico a, RegistroSemantico b) {

        String temporal = nuevoTemporal(TipoDato.FLOTANTE);

        if ("%".equals(operador)) {

            //fprem calcula ST0 mod ST1; se repite mientras el 8087 indique que es parcial (C2)
            String ciclo = nuevaEtiqueta("FPREM");
            usarDato("NX_BASURA");
            cargarFPU(b);
            cargarFPU(a);
            ponerEtiqueta(ciclo);
            instruccion("fprem");
            banderasFPU();
            instruccion("jp " + ciclo);
            instruccion("fstp dword ptr [" + temporal + "]");
            instruccion("fstp dword ptr [NX_BASURA]");

        } else {

            String operacion = "+".equals(operador) ? "fadd" : "-".equals(operador) ? "fsub"
                    : "*".equals(operador) ? "fmul" : "fdiv";
            cargarFPU(a);
            instruccionFPU(operacion, b);
            instruccion("fstp dword ptr [" + temporal + "]");

        }

        return RegistroSemantico.direccion(TipoDato.FLOTANTE, temporal);

    }

    private RegistroSemantico comparacionEntera(String operador, RegistroSemantico a, RegistroSemantico b) {

        String salto;

        switch (operador) {
            case "==": salto = "je"; break;
            case "!=": salto = "jne"; break;
            case "<": salto = "jl"; break;
            case ">": salto = "jg"; break;
            case "<=": salto = "jle"; break;
            default: salto = "jge"; break;
        }

        cargarAX(a);
        instruccion("cmp ax, " + operandoPalabra(b));
        return resultadoComparacion(salto);

    }

    private RegistroSemantico comparacionFlotante(String operador, RegistroSemantico a, RegistroSemantico b) {

        //Despues de sahf el resultado del 8087 queda como una comparacion sin signo
        String salto;

        switch (operador) {
            case "==": salto = "je"; break;
            case "!=": salto = "jne"; break;
            case "<": salto = "jb"; break;
            case ">": salto = "ja"; break;
            case "<=": salto = "jbe"; break;
            default: salto = "jae"; break;
        }

        cargarFPU(a);
        instruccionFPU("fcomp", b);
        banderasFPU();
        return resultadoComparacion(salto);

    }

    //Convierte las banderas de la ultima comparacion en un bool (1 o 0) guardado en un temporal
    private RegistroSemantico resultadoComparacion(String salto) {

        String temporal = nuevoTemporal(TipoDato.BOOLEANO);
        String verdadero = nuevaEtiqueta("V");

        instruccion("mov ax, 1");
        instruccion(salto + " " + verdadero);
        instruccion("xor ax, ax");
        ponerEtiqueta(verdadero);
        instruccion("mov word ptr [" + temporal + "], ax");

        return RegistroSemantico.direccion(TipoDato.BOOLEANO, temporal);

    }

    private RegistroSemantico igualdadCadenas(String operador, RegistroSemantico a, RegistroSemantico b) {

        String temporal = nuevoTemporal(TipoDato.BOOLEANO);
        usarRutina("NX_STR_EQ");

        instruccion("mov si, " + operandoPalabra(a));
        instruccion("mov di, " + operandoPalabra(b));
        instruccion("call NX_STR_EQ");

        if ("!=".equals(operador)) {
            instruccion("xor ax, 1");
        }

        instruccion("mov word ptr [" + temporal + "], ax");
        return RegistroSemantico.direccion(TipoDato.BOOLEANO, temporal);

    }

    private RegistroSemantico logica(String operador, RegistroSemantico a, RegistroSemantico b) {

        String temporal = nuevoTemporal(TipoDato.BOOLEANO);
        cargarAX(a);
        instruccion(operador + " ax, " + operandoPalabra(b));
        instruccion("mov word ptr [" + temporal + "], ax");
        return RegistroSemantico.direccion(TipoDato.BOOLEANO, temporal);

    }

    public RegistroSemantico negacionLogica(RegistroSemantico a) {

        String temporal = nuevoTemporal(TipoDato.BOOLEANO);
        cargarAX(a);
        instruccion("xor ax, 1");
        instruccion("mov word ptr [" + temporal + "], ax");
        return RegistroSemantico.direccion(TipoDato.BOOLEANO, temporal);

    }

    public RegistroSemantico negacionNumerica(RegistroSemantico a) {

        String temporal = nuevoTemporal(a.getTipo());

        if (a.getTipo() == TipoDato.FLOTANTE) {
            cargarFPU(a);
            instruccion("fchs");
            instruccion("fstp dword ptr [" + temporal + "]");
        } else {
            cargarAX(a);
            instruccion("neg ax");
            instruccion("mov word ptr [" + temporal + "], ax");
        }

        return RegistroSemantico.direccion(a.getTipo(), temporal);

    }

    //Copia un elemento de arreglo (a[i]) a un temporal para usarlo en una expresion
    public RegistroSemantico leerElemento(RegistroSemantico elemento) {

        TipoDato tipo = elemento.getTipo();
        String temporal = nuevoTemporal(tipo);
        String memoria = direccion(elemento);

        if (tipo == TipoDato.FLOTANTE) {
            usaFPU = true;
            instruccion("fld dword ptr " + memoria);
            instruccion("fstp dword ptr [" + temporal + "]");
        } else {
            instruccion("mov ax, word ptr " + memoria);
            instruccion("mov word ptr [" + temporal + "], ax");
        }

        return RegistroSemantico.direccion(tipo, temporal);

    }

    public RegistroSemantico llamar(Simbolo funcion, List<RegistroSemantico> argumentos) {

        //Se empilan de derecha a izquierda
        for (int i = argumentos.size() - 1; i >= 0; i--) {
            empilarArgumento(argumentos.get(i), funcion.getParametros().get(i));
        }

        instruccion("call " + funcion.getEtiqueta());
        TipoDato tipo = funcion.getTipo();

        if (tipo == TipoDato.VOID || tipo == TipoDato.DESCONOCIDO) {
            return RegistroSemantico.direccion(TipoDato.VOID, null);
        }

        String temporal = nuevoTemporal(tipo);

        if (tipo == TipoDato.FLOTANTE) {
            usaFPU = true;
            instruccion("fstp dword ptr [" + temporal + "]");
        } else {
            instruccion("mov word ptr [" + temporal + "], ax");
        }

        return RegistroSemantico.direccion(tipo, temporal);

    }

    private void empilarArgumento(RegistroSemantico valor, TipoDato tipoParametro) {

        if (tipoParametro == TipoDato.FLOTANTE) {

            //Un float ocupa dos palabras: se empila primero la alta para que en
            //memoria la baja quede en la direccion menor
            String base;

            if (!valor.esConocido() && valor.getTipo() == TipoDato.FLOTANTE) {
                base = direccionSegura(valor);
            } else {
                base = nuevoTemporal(TipoDato.FLOTANTE);
                cargarFPU(valor);
                instruccion("fstp dword ptr [" + base + "]");
            }

            instruccion("push word ptr [" + base + "+2]");
            instruccion("push word ptr [" + base + "]");

        } else if (valor.esConocido()) {

            cargarAX(valor);
            instruccion("push ax");

        } else {

            instruccion("push word ptr [" + direccionSegura(valor) + "]");

        }

    }

    // ======================================================================
    //  Instrucciones
    // ======================================================================

    public void asignar(RegistroSemantico destino, RegistroSemantico valor) {

        if (destino.getTipo() == TipoDato.FLOTANTE) {

            cargarFPU(valor);
            instruccion("fstp dword ptr " + direccion(destino));

        } else if (destino.getIndice() == null && valor.esConocido()) {

            instruccion("mov word ptr " + direccion(destino) + ", " + operandoPalabra(valor));

        } else {

            cargarAX(valor);
            instruccion("mov word ptr " + direccion(destino) + ", ax");

        }

    }

    //Toda variable del main empieza en 0 (o 0.0, false, "") al declararse
    public void asignarCero(Simbolo simbolo) {

        if (simbolo.getTipo() == TipoDato.FLOTANTE) {
            usaFPU = true;
            instruccion("fldz");
            instruccion("fstp dword ptr [" + simbolo.getEtiqueta() + "]");
        } else {
            instruccion("mov word ptr [" + simbolo.getEtiqueta() + "], 0");
        }

    }

    public void incrementar(RegistroSemantico destino, boolean incrementar) {

        String memoria = direccion(destino);

        if (destino.getTipo() == TipoDato.FLOTANTE) {

            usaFPU = true;
            usarDato("NX_UNO");
            instruccion("fld dword ptr " + memoria);
            instruccion((incrementar ? "fadd" : "fsub") + " dword ptr [NX_UNO]");
            instruccion("fstp dword ptr " + memoria);

        } else {

            instruccion((incrementar ? "inc" : "dec") + " word ptr " + memoria);

        }

    }

    //print(a, b, c): imprime los valores separados por un espacio y termina con un cambio de linea
    public void imprimir(List<RegistroSemantico> valores) {

        for (int i = 0; i < valores.size(); i++) {

            RegistroSemantico valor = valores.get(i);

            if (i > 0) {
                usarRutina("NX_PRINT_CHAR");
                instruccion("mov dl, ' '");
                instruccion("call NX_PRINT_CHAR");
            }

            switch (valor.getTipo()) {
                case FLOTANTE:
                    usarRutina("NX_PRINT_FLOAT");
                    cargarFPU(valor);
                    instruccion("call NX_PRINT_FLOAT");
                    break;
                case CADENA:
                    usarRutina("NX_PRINT_STR");
                    instruccion("mov si, " + operandoPalabra(valor));
                    instruccion("call NX_PRINT_STR");
                    break;
                case BOOLEANO:
                    usarRutina("NX_PRINT_BOOL");
                    cargarAX(valor);
                    instruccion("call NX_PRINT_BOOL");
                    break;
                default:
                    usarRutina("NX_PRINT_INT");
                    cargarAX(valor);
                    instruccion("call NX_PRINT_INT");
                    break;
            }

        }

        usarRutina("NX_NEWLINE");
        instruccion("call NX_NEWLINE");

    }

    public void leer(RegistroSemantico destino) {

        switch (destino.getTipo()) {
            case FLOTANTE:
                usaFPU = true;
                usarRutina("NX_READ_FLOAT");
                instruccion("call NX_READ_FLOAT");
                instruccion("fstp dword ptr " + direccion(destino));
                break;
            case CADENA:
                usarRutina("NX_READ_STR");
                String buffer = bufferLectura();
                instruccion("mov di, offset " + buffer);
                instruccion("call NX_READ_STR");
                instruccion("mov word ptr " + direccion(destino) + ", offset " + buffer);
                break;
            case BOOLEANO:
                usarRutina("NX_READ_BOOL");
                instruccion("call NX_READ_BOOL");
                instruccion("mov word ptr " + direccion(destino) + ", ax");
                break;
            default:
                usarRutina("NX_READ_INT");
                instruccion("call NX_READ_INT");
                instruccion("mov word ptr " + direccion(destino) + ", ax");
                break;
        }

    }

    //read() sin parametros: espera a que el usuario escriba una linea (y la ignora)
    public void leerLinea() {
        usarRutina("NX_READ_LINE");
        instruccion("call NX_READ_LINE");
    }

    //Salta a la etiqueta si la condicion es false. Se usa "jne + jmp" en lugar de un "je"
    //directo porque en el 8086 los saltos condicionales solo llegan a 127 bytes
    public void saltarSiFalso(RegistroSemantico condicion, String etiqueta) {

        if (condicion.esConocido()) {

            //Condicion constante (constant folding): if true no necesita salto, if false siempre salta
            if (!Boolean.TRUE.equals(condicion.getValor())) {
                saltar(etiqueta);
            }

            return;

        }

        String continuar = nuevaEtiqueta("SI");
        instruccion("cmp " + operandoPalabra(condicion) + ", 0");
        instruccion("jne " + continuar);
        saltar(etiqueta);
        ponerEtiqueta(continuar);

    }

    //return dentro del main: termina el programa
    public void terminarPrograma() {
        saltar("NX_FIN");
    }

    // ======================================================================
    //  Rutinas de apoyo
    // ======================================================================

    private void usarRutina(String nombre) {

        if (!rutinas.contains(nombre)) {

            for (String dependencia : dependencias(nombre)) {
                usarRutina(dependencia);
            }

            rutinas.add(nombre);

            for (String dato : datosDeRutina(nombre)) {
                usarDato(dato);
            }

        }

        if ("NX_PRINT_FLOAT".equals(nombre) || "NX_READ_FLOAT".equals(nombre)) {
            usaFPU = true;
        }

    }

    private void usarDato(String nombre) {
        datosApoyo.add(nombre);
    }

    private static String[] dependencias(String rutina) {

        switch (rutina) {
            case "NX_NEWLINE":
            case "NX_PRINT_STR":
            case "NX_PRINT_INT":
                return new String[] {"NX_PRINT_CHAR"};
            case "NX_PRINT_BOOL":
                return new String[] {"NX_PRINT_STR"};
            case "NX_PRINT_U32":
                return new String[] {"NX_DIV32", "NX_PRINT_CHAR"};
            case "NX_PRINT_FLOAT":
                return new String[] {"NX_PRINT_U32", "NX_DIV32", "NX_PRINT_CHAR"};
            case "NX_READ_INT":
            case "NX_READ_FLOAT":
            case "NX_READ_BOOL":
            case "NX_READ_STR":
                return new String[] {"NX_READ_LINE"};
            default:
                return new String[0];
        }

    }

    private static String[] datosDeRutina(String rutina) {

        switch (rutina) {
            case "NX_PRINT_BOOL": return new String[] {"NX_TXT_TRUE", "NX_TXT_FALSE"};
            case "NX_PRINT_FLOAT": return new String[] {"NX_SW", "NX_CIEN", "NX_D32"};
            case "NX_STR_EQ": return new String[] {"NX_VACIA"};
            case "NX_READ_LINE": return new String[] {"NX_BUF", "NX_CHAR"};
            case "NX_READ_FLOAT": return new String[] {"NX_DIEZ", "NX_TMPW"};
            default: return new String[0];
        }

    }

    private static String definicionDatoApoyo(String nombre) {

        switch (nombre) {
            case "NX_SW": return dato(nombre, "dw 0", "estado del 8087 (fstsw)");
            case "NX_UNO": return dato(nombre, "dd 1.0", null);
            case "NX_CIEN": return dato(nombre, "dd 100.0", null);
            case "NX_DIEZ": return dato(nombre, "dw 10", null);
            case "NX_TMPW": return dato(nombre, "dw 0", null);
            case "NX_D32": return dato(nombre, "dd 0", "entero de 32 bits para imprimir floats");
            case "NX_BASURA": return dato(nombre, "dd 0.0", null);
            case "NX_VACIA": return dato(nombre, "db 0", "string vacio");
            case "NX_TXT_TRUE": return dato(nombre, "db \"true\", 0", null);
            case "NX_TXT_FALSE": return dato(nombre, "db \"false\", 0", null);
            case "NX_BUF": return dato(nombre, "db 82 dup(0)", "linea leida con read");
            case "NX_CHAR": return dato(nombre, "db 0", null);
            default: return "";
        }

    }

    private static String codigoRutina(String nombre) {

        switch (nombre) {

            case "NX_PRINT_CHAR": return String.join("\n",
                    "; Imprime el caracter que esta en DL",
                    "NX_PRINT_CHAR proc",
                    "    push ax",
                    "    mov ah, 02h",
                    "    int 21h",
                    "    pop ax",
                    "    ret",
                    "NX_PRINT_CHAR endp");

            case "NX_NEWLINE": return String.join("\n",
                    "; Imprime un cambio de linea (CR LF)",
                    "NX_NEWLINE proc",
                    "    push dx",
                    "    mov dl, 13",
                    "    call NX_PRINT_CHAR",
                    "    mov dl, 10",
                    "    call NX_PRINT_CHAR",
                    "    pop dx",
                    "    ret",
                    "NX_NEWLINE endp");

            case "NX_PRINT_STR": return String.join("\n",
                    "; Imprime la cadena (terminada en 0) cuya direccion esta en SI",
                    "NX_PRINT_STR proc",
                    "    push dx",
                    "    push si",
                    "    test si, si",
                    "    jz NX_PS_FIN",
                    "NX_PS_CICLO:",
                    "    mov dl, byte ptr [si]",
                    "    test dl, dl",
                    "    jz NX_PS_FIN",
                    "    call NX_PRINT_CHAR",
                    "    inc si",
                    "    jmp NX_PS_CICLO",
                    "NX_PS_FIN:",
                    "    pop si",
                    "    pop dx",
                    "    ret",
                    "NX_PRINT_STR endp");

            case "NX_PRINT_INT": return String.join("\n",
                    "; Imprime el entero con signo que esta en AX",
                    "NX_PRINT_INT proc",
                    "    push ax",
                    "    push bx",
                    "    push cx",
                    "    push dx",
                    "    test ax, ax",
                    "    jns NX_PI_POSITIVO",
                    "    mov dl, '-'",
                    "    call NX_PRINT_CHAR",
                    "    neg ax",
                    "NX_PI_POSITIVO:",
                    "    xor cx, cx",
                    "    mov bx, 10",
                    "NX_PI_DIVIDIR:",
                    "    xor dx, dx",
                    "    div bx",
                    "    push dx",
                    "    inc cx",
                    "    test ax, ax",
                    "    jnz NX_PI_DIVIDIR",
                    "NX_PI_MOSTRAR:",
                    "    pop dx",
                    "    add dl, '0'",
                    "    call NX_PRINT_CHAR",
                    "    loop NX_PI_MOSTRAR",
                    "    pop dx",
                    "    pop cx",
                    "    pop bx",
                    "    pop ax",
                    "    ret",
                    "NX_PRINT_INT endp");

            case "NX_PRINT_BOOL": return String.join("\n",
                    "; Imprime true o false segun AX (1 o 0)",
                    "NX_PRINT_BOOL proc",
                    "    push si",
                    "    mov si, offset NX_TXT_FALSE",
                    "    test ax, ax",
                    "    jz NX_PB_MOSTRAR",
                    "    mov si, offset NX_TXT_TRUE",
                    "NX_PB_MOSTRAR:",
                    "    call NX_PRINT_STR",
                    "    pop si",
                    "    ret",
                    "NX_PRINT_BOOL endp");

            case "NX_DIV32": return String.join("\n",
                    "; Divide DX:AX (32 bits sin signo) entre CX",
                    "; Deja el cociente en DX:AX y el residuo en BX",
                    "NX_DIV32 proc",
                    "    push si",
                    "    mov si, ax",
                    "    mov ax, dx",
                    "    xor dx, dx",
                    "    div cx",
                    "    mov bx, ax",
                    "    mov ax, si",
                    "    div cx",
                    "    mov si, dx",
                    "    mov dx, bx",
                    "    mov bx, si",
                    "    pop si",
                    "    ret",
                    "NX_DIV32 endp");

            case "NX_PRINT_U32": return String.join("\n",
                    "; Imprime el entero de 32 bits sin signo que esta en DX:AX",
                    "NX_PRINT_U32 proc",
                    "    push ax",
                    "    push bx",
                    "    push cx",
                    "    push dx",
                    "    push di",
                    "    xor di, di",
                    "NX_PU_DIVIDIR:",
                    "    mov cx, 10",
                    "    call NX_DIV32",
                    "    push bx",
                    "    inc di",
                    "    mov cx, ax",
                    "    or cx, dx",
                    "    jnz NX_PU_DIVIDIR",
                    "NX_PU_MOSTRAR:",
                    "    pop dx",
                    "    add dl, '0'",
                    "    call NX_PRINT_CHAR",
                    "    dec di",
                    "    jnz NX_PU_MOSTRAR",
                    "    pop di",
                    "    pop dx",
                    "    pop cx",
                    "    pop bx",
                    "    pop ax",
                    "    ret",
                    "NX_PRINT_U32 endp");

            case "NX_PRINT_FLOAT": return String.join("\n",
                    "; Imprime con dos decimales el float que esta en ST0 (lo saca de la pila del 8087)",
                    "NX_PRINT_FLOAT proc",
                    "    push ax",
                    "    push bx",
                    "    push cx",
                    "    push dx",
                    "    ftst",
                    "    fstsw word ptr [NX_SW]",
                    "    fwait",
                    "    mov ax, word ptr [NX_SW]",
                    "    sahf",
                    "    jae NX_PF_POSITIVO",
                    "    mov dl, '-'",
                    "    call NX_PRINT_CHAR",
                    "    fchs",
                    "NX_PF_POSITIVO:",
                    "    fmul dword ptr [NX_CIEN]",
                    "    fistp dword ptr [NX_D32]",
                    "    fwait",
                    "    mov ax, word ptr [NX_D32]",
                    "    mov dx, word ptr [NX_D32+2]",
                    "    mov cx, 100",
                    "    call NX_DIV32",
                    "    call NX_PRINT_U32",
                    "    mov dl, '.'",
                    "    call NX_PRINT_CHAR",
                    "    mov ax, bx",
                    "    mov bl, 10",
                    "    div bl",
                    "    mov bh, ah",
                    "    mov dl, al",
                    "    add dl, '0'",
                    "    call NX_PRINT_CHAR",
                    "    mov dl, bh",
                    "    add dl, '0'",
                    "    call NX_PRINT_CHAR",
                    "    pop dx",
                    "    pop cx",
                    "    pop bx",
                    "    pop ax",
                    "    ret",
                    "NX_PRINT_FLOAT endp");

            case "NX_STR_EQ": return String.join("\n",
                    "; Compara las cadenas de SI y DI. AX = 1 si son iguales, 0 si no",
                    "NX_STR_EQ proc",
                    "    push bx",
                    "    push si",
                    "    push di",
                    "    test si, si",
                    "    jnz NX_SE_SI_LISTO",
                    "    mov si, offset NX_VACIA",
                    "NX_SE_SI_LISTO:",
                    "    test di, di",
                    "    jnz NX_SE_COMPARAR",
                    "    mov di, offset NX_VACIA",
                    "NX_SE_COMPARAR:",
                    "    mov al, byte ptr [si]",
                    "    mov bl, byte ptr [di]",
                    "    cmp al, bl",
                    "    jne NX_SE_DISTINTAS",
                    "    test al, al",
                    "    jz NX_SE_IGUALES",
                    "    inc si",
                    "    inc di",
                    "    jmp NX_SE_COMPARAR",
                    "NX_SE_IGUALES:",
                    "    mov ax, 1",
                    "    jmp NX_SE_FIN",
                    "NX_SE_DISTINTAS:",
                    "    xor ax, ax",
                    "NX_SE_FIN:",
                    "    pop di",
                    "    pop si",
                    "    pop bx",
                    "    ret",
                    "NX_STR_EQ endp");

            case "NX_READ_LINE": return String.join("\n",
                    "; Lee una linea de la entrada estandar (teclado o archivo redirigido) en NX_BUF",
                    "; usando int 21h funcion 3Fh caracter por caracter, y la termina en 0",
                    "NX_READ_LINE proc",
                    "    push ax",
                    "    push bx",
                    "    push cx",
                    "    push dx",
                    "    push si",
                    "    xor si, si",
                    "NX_RL_CICLO:",
                    "    mov ah, 3Fh",
                    "    xor bx, bx",
                    "    mov cx, 1",
                    "    mov dx, offset NX_CHAR",
                    "    int 21h",
                    "    jc NX_RL_FIN",
                    "    test ax, ax",
                    "    jz NX_RL_FIN",
                    "    mov al, byte ptr [NX_CHAR]",
                    "    cmp al, 10",
                    "    je NX_RL_FIN",
                    "    cmp al, 13",
                    "    je NX_RL_CICLO",
                    "    cmp si, 80",
                    "    jae NX_RL_CICLO",
                    "    mov byte ptr [NX_BUF+si], al",
                    "    inc si",
                    "    jmp NX_RL_CICLO",
                    "NX_RL_FIN:",
                    "    mov byte ptr [NX_BUF+si], 0",
                    "    pop si",
                    "    pop dx",
                    "    pop cx",
                    "    pop bx",
                    "    pop ax",
                    "    ret",
                    "NX_READ_LINE endp");

            case "NX_READ_INT": return String.join("\n",
                    "; Lee un entero con signo y lo deja en AX",
                    "NX_READ_INT proc",
                    "    push bx",
                    "    push cx",
                    "    push dx",
                    "    push si",
                    "    call NX_READ_LINE",
                    "    mov si, offset NX_BUF",
                    "    xor bx, bx",
                    "    xor cx, cx",
                    "NX_RI_ESPACIOS:",
                    "    mov al, byte ptr [si]",
                    "    cmp al, ' '",
                    "    jne NX_RI_SIGNO",
                    "    inc si",
                    "    jmp NX_RI_ESPACIOS",
                    "NX_RI_SIGNO:",
                    "    cmp al, '-'",
                    "    jne NX_RI_DIGITOS",
                    "    mov cx, 1",
                    "    inc si",
                    "NX_RI_DIGITOS:",
                    "    mov al, byte ptr [si]",
                    "    cmp al, '0'",
                    "    jb NX_RI_FIN",
                    "    cmp al, '9'",
                    "    ja NX_RI_FIN",
                    "    sub al, '0'",
                    "    xor ah, ah",
                    "    push ax",
                    "    mov ax, bx",
                    "    mov dx, 10",
                    "    mul dx",
                    "    mov bx, ax",
                    "    pop ax",
                    "    add bx, ax",
                    "    inc si",
                    "    jmp NX_RI_DIGITOS",
                    "NX_RI_FIN:",
                    "    mov ax, bx",
                    "    jcxz NX_RI_LISTO",
                    "    neg ax",
                    "NX_RI_LISTO:",
                    "    pop si",
                    "    pop dx",
                    "    pop cx",
                    "    pop bx",
                    "    ret",
                    "NX_READ_INT endp");

            case "NX_READ_FLOAT": return String.join("\n",
                    "; Lee un numero real (por ejemplo -12.75) y lo deja en ST0",
                    "NX_READ_FLOAT proc",
                    "    push ax",
                    "    push cx",
                    "    push dx",
                    "    push si",
                    "    call NX_READ_LINE",
                    "    mov si, offset NX_BUF",
                    "    xor cx, cx",
                    "    xor dx, dx",
                    "    fldz",
                    "NX_RF_ESPACIOS:",
                    "    mov al, byte ptr [si]",
                    "    cmp al, ' '",
                    "    jne NX_RF_SIGNO",
                    "    inc si",
                    "    jmp NX_RF_ESPACIOS",
                    "NX_RF_SIGNO:",
                    "    cmp al, '-'",
                    "    jne NX_RF_DIGITOS",
                    "    mov dl, 1",
                    "    inc si",
                    "NX_RF_DIGITOS:",
                    "    mov al, byte ptr [si]",
                    "    cmp al, '.'",
                    "    jne NX_RF_ES_DIGITO",
                    "    mov dh, 1",
                    "    inc si",
                    "    jmp NX_RF_DIGITOS",
                    "NX_RF_ES_DIGITO:",
                    "    cmp al, '0'",
                    "    jb NX_RF_ESCALAR",
                    "    cmp al, '9'",
                    "    ja NX_RF_ESCALAR",
                    "    sub al, '0'",
                    "    xor ah, ah",
                    "    mov word ptr [NX_TMPW], ax",
                    "    fimul word ptr [NX_DIEZ]",
                    "    fiadd word ptr [NX_TMPW]",
                    "    test dh, dh",
                    "    jz NX_RF_SIGUIENTE",
                    "    inc cx",
                    "NX_RF_SIGUIENTE:",
                    "    inc si",
                    "    jmp NX_RF_DIGITOS",
                    "NX_RF_ESCALAR:",
                    "    jcxz NX_RF_SIGNO_FINAL",
                    "NX_RF_DIVIDIR:",
                    "    fidiv word ptr [NX_DIEZ]",
                    "    loop NX_RF_DIVIDIR",
                    "NX_RF_SIGNO_FINAL:",
                    "    test dl, dl",
                    "    jz NX_RF_LISTO",
                    "    fchs",
                    "NX_RF_LISTO:",
                    "    pop si",
                    "    pop dx",
                    "    pop cx",
                    "    pop ax",
                    "    ret",
                    "NX_READ_FLOAT endp");

            case "NX_READ_BOOL": return String.join("\n",
                    "; Lee un bool: true (o 1) deja AX = 1, cualquier otra cosa deja AX = 0",
                    "NX_READ_BOOL proc",
                    "    push si",
                    "    call NX_READ_LINE",
                    "    mov si, offset NX_BUF",
                    "NX_RB_ESPACIOS:",
                    "    mov al, byte ptr [si]",
                    "    cmp al, ' '",
                    "    jne NX_RB_REVISAR",
                    "    inc si",
                    "    jmp NX_RB_ESPACIOS",
                    "NX_RB_REVISAR:",
                    "    cmp al, 't'",
                    "    je NX_RB_VERDADERO",
                    "    cmp al, 'T'",
                    "    je NX_RB_VERDADERO",
                    "    cmp al, '1'",
                    "    je NX_RB_VERDADERO",
                    "    xor ax, ax",
                    "    jmp NX_RB_FIN",
                    "NX_RB_VERDADERO:",
                    "    mov ax, 1",
                    "NX_RB_FIN:",
                    "    pop si",
                    "    ret",
                    "NX_READ_BOOL endp");

            case "NX_READ_STR": return String.join("\n",
                    "; Lee una linea y la copia (terminada en 0) en la direccion que esta en DI",
                    "NX_READ_STR proc",
                    "    push ax",
                    "    push si",
                    "    push di",
                    "    call NX_READ_LINE",
                    "    mov si, offset NX_BUF",
                    "NX_RS_COPIAR:",
                    "    mov al, byte ptr [si]",
                    "    mov byte ptr [di], al",
                    "    inc si",
                    "    inc di",
                    "    test al, al",
                    "    jnz NX_RS_COPIAR",
                    "    pop di",
                    "    pop si",
                    "    pop ax",
                    "    ret",
                    "NX_READ_STR endp");

            default: return "";

        }

    }

    // ======================================================================
    //  Archivo final
    // ======================================================================

    public String generar(String nombrePrograma, String nombreArchivo) {

        String base = nombreArchivo == null ? "programa" : nombreArchivo;
        StringBuilder asm = new StringBuilder();

        asm.append("; ==================================================================\n");
        asm.append(";  Programa NOVAX: ").append(ascii(nombrePrograma == null ? "" : nombrePrograma)).append('\n');
        asm.append(";  Codigo generado por el compilador de NOVAX\n");
        asm.append(";  Ensamblador 8086").append(usaFPU ? " + 8087" : "").append(" para DOS (TASM o MASM)\n");
        asm.append(";\n");
        asm.append(";  Para ensamblar y ejecutar en DOSBox:\n");
        asm.append(";     tasm ").append(base).append(".asm      (o con MASM: masm ").append(base).append(".asm;)\n");
        asm.append(";     tlink ").append(base).append(".obj     (o con MASM: link ").append(base).append(".obj;)\n");
        asm.append(";     ").append(base).append(".exe\n");
        asm.append("; ==================================================================\n\n");

        asm.append(".model small\n");
        asm.append(".stack 1000h\n");

        if (usaFPU) {
            asm.append(".8087\n");
        }

        asm.append("\n.data\n");
        seccion(asm, "variables globales", datosGlobales);
        seccion(asm, "variables del main", datosMain);
        seccion(asm, "constantes (strings y floats)", datosLiterales);
        seccion(asm, "temporales", datosTemporales);

        StringBuilder apoyo = new StringBuilder();

        for (String dato : datosApoyo) {
            apoyo.append(definicionDatoApoyo(dato));
        }

        //NX_NULO solo aparece si se genero codigo con un valor que tuvo error semantico.
        //En ese caso el .asm no se guarda, pero se define para que el texto sea valido
        if (principal.texto.indexOf("NX_NULO") >= 0 || inicializacionGlobal.texto.indexOf("NX_NULO") >= 0
                || String.join("", codigoFunciones).contains("NX_NULO")) {
            apoyo.append(dato("NX_NULO", "dw 0", null));
        }

        seccion(asm, "datos de las rutinas de apoyo", apoyo);

        asm.append("\n.code\n");
        asm.append("main proc\n");
        asm.append("    mov ax, @data\n");
        asm.append("    mov ds, ax\n");

        if (usaFPU) {
            asm.append("    finit\n");
        }

        if (inicializacionGlobal.texto.length() > 0) {
            asm.append("\n; ---------- inicializacion de variables globales ----------\n");
            asm.append(inicializacionGlobal.texto);
        }

        asm.append("\n; ---------- codigo del main ----------\n");
        asm.append(principal.texto);
        asm.append("\nNX_FIN:\n");
        asm.append("    mov ax, 4C00h\n");
        asm.append("    int 21h\n");
        asm.append("main endp\n");

        if (!codigoFunciones.isEmpty()) {

            asm.append("\n; ---------- funciones ----------\n");

            for (String funcion : codigoFunciones) {
                asm.append('\n').append(funcion);
            }

        }

        if (!rutinas.isEmpty()) {

            asm.append("\n; ---------- rutinas de apoyo ----------\n");

            for (String rutina : rutinas) {
                asm.append('\n').append(codigoRutina(rutina)).append('\n');
            }

        }

        asm.append("\nend main\n");
        return asm.toString();

    }

    private static void seccion(StringBuilder asm, String titulo, CharSequence contenido) {

        if (contenido.length() > 0) {
            asm.append("; ---------- ").append(titulo).append(" ----------\n");
            asm.append(contenido);
        }

    }

    // ======================================================================
    //  Utilidades de formato
    // ======================================================================

    private static String dato(String etiqueta, String definicion, String comentario) {

        StringBuilder linea = new StringBuilder();
        linea.append(String.format("%-16s %s", etiqueta, definicion));

        if (comentario != null && !comentario.isEmpty()) {

            while (linea.length() < 44) {
                linea.append(' ');
            }

            linea.append(" ; ").append(ascii(comentario));

        }

        return linea.append('\n').toString();

    }

    //db con el texto entre comillas y un 0 al final. Los caracteres que no se pueden
    //escribir entre comillas (tildes, comillas, etc) se ponen como numero
    private static String definicionCadena(String etiqueta, String valor) {

        List<String> partes = new ArrayList<>();
        StringBuilder texto = new StringBuilder();

        for (char caracter : valor.toCharArray()) {

            if (caracter >= 32 && caracter < 127 && caracter != '"') {

                texto.append(caracter);

                if (texto.length() >= 50) {
                    partes.add("\"" + texto + "\"");
                    texto.setLength(0);
                }

            } else {

                if (texto.length() > 0) {
                    partes.add("\"" + texto + "\"");
                    texto.setLength(0);
                }

                partes.add(String.valueOf(byteDOS(caracter)));

            }

        }

        if (texto.length() > 0) {
            partes.add("\"" + texto + "\"");
        }

        partes.add("0");

        StringBuilder resultado = new StringBuilder();
        StringBuilder linea = new StringBuilder();
        boolean primera = true;

        for (String parte : partes) {

            if (linea.length() > 0 && linea.length() + parte.length() > 60) {
                resultado.append(String.format("%-16s db %s\n", primera ? etiqueta : "", linea));
                primera = false;
                linea.setLength(0);
            }

            if (linea.length() > 0) {
                linea.append(", ");
            }

            linea.append(parte);

        }

        resultado.append(String.format("%-16s db %s\n", primera ? etiqueta : "", linea));
        return resultado.toString();

    }

    //Codigo del caracter en la pagina de codigos de DOS (437) para que las tildes se vean bien
    private static int byteDOS(char caracter) {

        switch (caracter) {
            case 'á': return 0xA0;
            case 'é': return 0x82;
            case 'í': return 0xA1;
            case 'ó': return 0xA2;
            case 'ú': return 0xA3;
            case 'ñ': return 0xA4;
            case 'Ñ': return 0xA5;
            case 'ü': return 0x81;
            case 'Ü': return 0x9A;
            case 'É': return 0x90;
            case '¿': return 0xA8;
            case '¡': return 0xAD;
            default: return caracter < 256 ? caracter : '?';
        }

    }

    //Quita tildes y caracteres raros para los comentarios del .asm
    private static String ascii(String texto) {

        String normalizado = java.text.Normalizer.normalize(texto, java.text.Normalizer.Form.NFD);
        StringBuilder resultado = new StringBuilder();

        for (char caracter : normalizado.toCharArray()) {

            if (caracter == '\t') {
                resultado.append(' ');
            } else if (caracter >= 32 && caracter < 127) {
                resultado.append(caracter);
            } else if (Character.getType(caracter) != Character.NON_SPACING_MARK) {
                resultado.append('?');
            }

        }

        return resultado.toString();

    }

    //Un int de NOVAX ocupa 16 bits en el 8086 (de -32768 a 32767)
    public static long int16(long valor) {
        return (short) valor;
    }

    private static String real(double valor) {

        String texto = Float.toString((float) valor);

        if (texto.contains("E") && !texto.contains(".")) {
            texto = texto.replace("E", ".0E");
        }

        return texto;

    }

}
