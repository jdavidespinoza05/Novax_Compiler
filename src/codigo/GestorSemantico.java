package codigo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

public class GestorSemantico {

    //Considerar si usar Control, probablemente mejor quitarlo?
    private static class Control {

        private  String clase;
        private  String salida;
        private  String prueba;
        private  String actualizar;
        private boolean tieneElse;
        private String codigoActualizacion = "";

        private Control(String clase, String salida, String prueba, String actualizar) {
            this.clase = clase;
            this.salida = salida;
            this.prueba = prueba;
            this.actualizar = actualizar;
        }

    }

    private final TablaSimbolos tabla = new TablaSimbolos();
    private final PilaSemantica pila = new PilaSemantica();
    private final List<String> errores = new ArrayList<>();

    //Evaluar StringBuilder, porque se usa, para que
    private final StringBuilder codigoGlobal = new StringBuilder();
    private final StringBuilder codigoInicializacionGlobal = new StringBuilder();
    private final StringBuilder codigoPrincipal = new StringBuilder();

    private final Deque<Control> controles = new ArrayDeque<>();

    private int siguienteTemporal;  //temporal = test?
    private int siguienteEtiqueta;  //cambiar nombre
    private boolean enPrincipal;
    private boolean capturandoActualizacion;
    private Simbolo funcionActual;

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

    public void entrarAlcance(String nombre) {
        tabla.entrarAlcance(nombre);
    }

    public void salirAlcance() {
        tabla.salirAlcance();
    }

    //Explicacion breve
    public void declarar(String nombre, String categoria, TipoDato tipo, int linea) {

        Simbolo simbolo = new Simbolo(nombre, categoria, tipo, linea, tabla.getAmbitoActual());

        if (!tabla.declarar(simbolo)) {
            agregarError(linea, "la " + categoria + " '" + nombre + "' ya fue declarada en este alcance");
            return;
        }

        if ("parametro".equals(categoria) && funcionActual != null) {
            funcionActual.agregarParametro(tipo);
        }

        if (tabla.estaEnAlcanceGlobal() && ("variable".equals(categoria) || "constante".equals(categoria))) {
            codigoGlobal.append(nombre).append(": .").append(directiva(tipo)).append(" 0\n");
        } else if (enPrincipal && "principal".equals(simbolo.getAmbito()) && ("variable".equals(categoria) || "constante".equals(categoria))) {
            codigoGlobal.append(nombre).append(": .").append(directiva(tipo)).append(" 0\n");
        }

    }

    public void declararVariable(String nombre, TipoDato tipo, int linea,  RegistroSemantico inicial, boolean constante) {
        
        boolean duplicada = tabla.buscarLocal(nombre) != null;

        recuerdaTipo(tipo);
        recuerdaId(nombre);
        insertarTS(constante ? "constante" : "variable", linea);

        if (duplicada) {
            return;
        }

        Simbolo simbolo = tabla.buscarLocal(nombre);

        if (inicial == null) {

            if (constante && simbolo != null) {
                simbolo.setConstante(true);
            }
            return;
        }

        RegistroSemantico destino = new RegistroSemantico(tipo, nombre);

        if (!validarAsignacion(destino, inicial, linea)) {

            if (constante && simbolo != null) {
                simbolo.setConstante(true);
            }
            return;
        }

        String instruccion = inicial.getCodigo() + "MOV " + nombre + ", " + obtenerFuente(inicial) + "\n";

        if (tabla.estaEnAlcanceGlobal()) {
            codigoInicializacionGlobal.append(instruccion);
        } else {
            emitir(instruccion);
        }

        if (constante && simbolo != null) {
            simbolo.setConstante(true);
        }

    }

    public void declararConstante(String nombre, TipoDato tipo, int linea) {

        Simbolo simbolo = new Simbolo(nombre, "constante", tipo, linea, tabla.getAmbitoActual());
        simbolo.setConstante(true);

        if (!tabla.declarar(simbolo)) {
            agregarError(linea, "la constante '" + nombre + "' ya fue declarada en este alcance");
        } else if (tabla.estaEnAlcanceGlobal()) {
            codigoGlobal.append(nombre).append(": .").append(directiva(tipo)).append(" 0\n");
        }

    }

    public void declararGlobal(String nombre, String categoria, TipoDato tipo, int linea) {

        if (!tabla.declararGlobal(new Simbolo(nombre, categoria, tipo, linea, "global"))) {
            agregarError(linea, "la " + categoria + " '" + nombre + "' ya fue declarada en el alcance global");
        }

    }

    //Funcion que inserta en la tabla de simbolos los identificadores 
    //en pila hasta que encuentra un RS_Tipo, luego agrega a la
    //tabla esos identificadores con el tipo que encuentra
    public void insertarTS(String categoria, int linea) {

        RegistroSemantico tope = pila.topePila();
        List<RegistroSemantico> identificadores = new ArrayList<>();

        while (tope != null && !"RS_Tipo".equals(tope.getClase())) {
            identificadores.add(pila.hacerPop());
            tope = pila.topePila();
        }

        if (tope != null) {

            RegistroSemantico tipo = pila.hacerPop();

            for (RegistroSemantico identificador : identificadores) {
                declarar(identificador.getDireccion(), categoria, tipo.getTipo(), linea);
            }

        }
    }


    public Simbolo iniciarFuncion(String nombre, int linea, List<RegistroSemantico> parametros) {

        Simbolo existente = tabla.buscarGlobal(nombre);
        declararGlobal(nombre, "funcion", TipoDato.DESCONOCIDO, linea);
        funcionActual = existente == null ? tabla.buscarGlobal(nombre) : null;

        if (funcionActual != null && parametros != null) {

            for (RegistroSemantico parametro : parametros) {
        
                funcionActual.agregarParametro(parametro.getTipo());

            }

        }

        return funcionActual;
    }

    //Explicacion breve
    public void definirRetornoFuncion(TipoDato tipo) {

        if (funcionActual != null && "funcion".equals(funcionActual.getCategoria())) {
            funcionActual.setTipo(tipo);
        }
    }

    public void finalizarFuncion() {
        funcionActual = null;
        salirAlcance();
    }

    //Explicacion breve
    public RegistroSemantico resolver(String nombre, int linea) {

        Simbolo simbolo = tabla.buscar(nombre);

        if (simbolo == null) {

            agregarError(linea, "el identificador '" + nombre + "' no ha sido declarado");

            Simbolo erroneo = new Simbolo(nombre, "ERROR", TipoDato.DESCONOCIDO, linea, tabla.getAmbitoActual());
            tabla.declarar(erroneo);

            return new RegistroSemantico(TipoDato.DESCONOCIDO, nombre);

        }

        return new RegistroSemantico(simbolo.getTipo(), nombre);
    }

    public RegistroSemantico recuerdaVariable(String nombre, int linea) {

        RegistroSemantico registro = resolver(nombre, linea);
        pila.hacerPush(registro);

        return registro;

    }

    public void recuerdaOperador(String operador) {

        pila.hacerPush(RegistroSemantico.registro("RS_Operador", TipoDato.DESCONOCIDO, operador));

    }

    public boolean validarAsignacion(RegistroSemantico destino, RegistroSemantico expresion, int linea) {

        if (destino == null || expresion == null || destino.getTipo() == TipoDato.DESCONOCIDO 
        || expresion.getTipo() == TipoDato.DESCONOCIDO) {
            return false;
        }

        Simbolo simboloDestino = tabla.buscar(destino.getDireccion());

        if (simboloDestino != null && simboloDestino.esConstante()) {

            agregarError(linea, "no se puede asignar un valor a la constante '" + simboloDestino.getNombre() + "'");

            return false;
        }

        if (destino.getTipo() != expresion.getTipo() && !(destino.getTipo() == TipoDato.FLOTANTE 
        && expresion.getTipo() == TipoDato.ENTERO)) {
            
            agregarError(linea, "tipos incompatibles en asignacion: se esperaba " + 
            nombreTipo(destino.getTipo()) + " y se encontro " + nombreTipo(expresion.getTipo()));

            return false;
        }

        return true;
    }

    //Explicacion breve, cambiar nombre?
    public RegistroSemantico resolverLlamada(String nombre, int linea, List<RegistroSemantico> argumentos) {
        
        Simbolo simbolo = tabla.buscar(nombre);

        if (simbolo == null) {

            agregarError(linea, "la funcion '" + nombre + "' no ha sido declarada");

            return new RegistroSemantico(TipoDato.DESCONOCIDO, nombre);
        }

        if (!"funcion".equals(simbolo.getCategoria())) {

            agregarError(linea, "'" + nombre + "' no es una funcion");

            return new RegistroSemantico(TipoDato.DESCONOCIDO, nombre);
        }

        List<RegistroSemantico> args = argumentos == null ? new ArrayList<>() : argumentos;
        List<TipoDato> parametros = simbolo.getParametros();

        if (args.size() != parametros.size()) {

            agregarError(linea, "la funcion '" + nombre + "' espera " + parametros.size() + 
            " parametro(s) y recibio " + args.size());
        }

        for (int i = 0; i < Math.min(args.size(), parametros.size()); i++) {

            if (!tiposCompatibles(parametros.get(i), args.get(i).getTipo())) {

                agregarError(linea, "el parametro " + (i + 1) + " de la funcion '" + nombre +
                "' debe ser " + nombreTipo(parametros.get(i)) + " y se encontro " + 
                nombreTipo(args.get(i).getTipo()));
            }
        }

        StringBuilder codigo = new StringBuilder();

        for (RegistroSemantico argumento : args) {
            codigo.append(argumento.getCodigo());
        }

        String temporal = nuevoTemporal();

        codigo.append("CALL ").append(nombre).append(", ").append(String.join(", ", fuentes(args)))
        .append("\n").append("MOV ").append(temporal).append(", RET\n");
        
        return new RegistroSemantico(simbolo.getTipo(), temporal, codigo.toString(), false, null);
    
    }

    public void validarCondicion(RegistroSemantico condicion, int linea) {

        if (condicion != null && condicion.getTipo() != TipoDato.BOOLEANO 
        && condicion.getTipo() != TipoDato.DESCONOCIDO) {
            
            agregarError(linea, "la condicion debe ser una expresion booleana");
        
        }

    }

    //Explicacion breve
    public RegistroSemantico constante(TipoDato tipo, String lexema) {

        Object valor = lexema;

        try {

            switch (tipo) {
                case ENTERO:
                    if (lexema.startsWith("0x") || lexema.startsWith("0X")) {
                        valor = Long.parseLong(lexema.substring(2), 16);
                    } else if (lexema.length() > 1 && lexema.startsWith("0")) {
                        valor = Long.parseLong(lexema.substring(1), 8);
                    } else {
                        valor = Long.parseLong(lexema);
                    }
                    break;
                case FLOTANTE:
                    valor = Double.parseDouble(lexema);
                    break;
                case BOOLEANO:
                    valor = Boolean.valueOf(lexema);
                    break;
                case CADENA:
                    valor = lexema.length() >= 2 ? lexema.substring(1, lexema.length() - 1) : lexema;
                    break;
                default:
                    break;
            }

        } catch (NumberFormatException ex) {

            agregarError(0, "constante numerica invalida '" + lexema + "'");
            tipo = TipoDato.DESCONOCIDO;

        }

        return new RegistroSemantico(tipo, String.valueOf(valor), "", true, valor);
    
    }

    public RegistroSemantico evalBinary(RegistroSemantico izquierdo, RegistroSemantico derecho, String operador, int linea) {
        
        TipoDato tipo = operar(izquierdo.getTipo(), derecho.getTipo(), operador, linea);

        if (tipo == TipoDato.DESCONOCIDO) {
            return new RegistroSemantico(tipo, "ERROR");
        }

        if (izquierdo.esConocido() && derecho.esConocido()) {

            try {

                Object valor = calcular(izquierdo.getValor(), derecho.getValor(), operador);

                return new RegistroSemantico(tipo, String.valueOf(valor), "", true, valor);
            
            } catch (ArithmeticException ex) {

                agregarError(linea, "division entre cero en expresion constante");

                return new RegistroSemantico(TipoDato.DESCONOCIDO, "ERROR");
            }

        }

        String temporal = nuevoTemporal();
        String opcode = opcode(operador);
        String codigo = izquierdo.getCodigo() + derecho.getCodigo() + "LOAD R1, " + 
        obtenerFuente(izquierdo) + "\n" + opcode + " R1, " + obtenerFuente(derecho) + 
        "\n" + "STORE " + temporal + ", R1\n";

        return new RegistroSemantico(tipo, temporal, codigo, false, null);

    }

    //Cambiar nombre negar?
    public RegistroSemantico negar(RegistroSemantico expresion, int linea) {

        if (expresion.getTipo() != TipoDato.BOOLEANO && expresion.getTipo() != TipoDato.DESCONOCIDO) {

            agregarError(linea, "el operador 'not' requiere una expresion booleana");

            return new RegistroSemantico(TipoDato.DESCONOCIDO, "ERROR");

        }

        if (expresion.esConocido()) {

            Object valor = !Boolean.TRUE.equals(expresion.getValor());

            return new RegistroSemantico(TipoDato.BOOLEANO, String.valueOf(valor),"", true, valor);
        }

        String temporal = nuevoTemporal();
        
        return new RegistroSemantico(TipoDato.BOOLEANO, temporal, expresion.getCodigo() + "NOT " +
        temporal + ", " + obtenerFuente(expresion) + "\n", false, null);

    }

    //Cambiar nombre negar?
    public RegistroSemantico negarNumero(RegistroSemantico expresion, int linea) {

        if (expresion.getTipo() != TipoDato.ENTERO && expresion.getTipo() != TipoDato.FLOTANTE
        && expresion.getTipo() != TipoDato.DESCONOCIDO) {

            agregarError(linea, "el operador unario '-' requiere un numero");

            return new RegistroSemantico(TipoDato.DESCONOCIDO, "ERROR");
        }

        if (expresion.esConocido()) {

            Object valor = expresion.getValor() instanceof Double 
            ? -((Double) expresion.getValor())
            : -((Number) expresion.getValor()).longValue();

            return new RegistroSemantico(expresion.getTipo(), String.valueOf(valor),"", true, valor);

        }

        String temporal = nuevoTemporal();

        return new RegistroSemantico(expresion.getTipo(), temporal, expresion.getCodigo() + "NEG " +
        temporal + ", " + obtenerFuente(expresion) + "\n", false, null);

    }

    //Cambiar operar
    public TipoDato operar(TipoDato izquierdo, TipoDato derecho, String operador, int linea) {

        if (izquierdo == TipoDato.DESCONOCIDO || derecho == TipoDato.DESCONOCIDO) {
            return TipoDato.DESCONOCIDO;
        }

        if ("or".equals(operador) || "and".equals(operador)) {

            if (izquierdo == TipoDato.BOOLEANO && derecho == TipoDato.BOOLEANO) {
                return TipoDato.BOOLEANO;
            }

        } else if ("==".equals(operador) || "!=".equals(operador)) {

            if (izquierdo == derecho || tiposNumericos(izquierdo, derecho)) {
                return TipoDato.BOOLEANO;
            }

        } else if ("<".equals(operador) || ">".equals(operador) || "<=".equals(operador) ||
         ">=".equals(operador)) {

            if (tiposNumericos(izquierdo, derecho)) {
                return TipoDato.BOOLEANO;
            }

        } else if (tiposNumericos(izquierdo, derecho)) {

            return izquierdo == TipoDato.FLOTANTE 
            || derecho == TipoDato.FLOTANTE 
            ? TipoDato.FLOTANTE : TipoDato.ENTERO;

        }

        agregarError(linea, "operacion '" + operador + "' no valida para " + nombreTipo(izquierdo) +
        " y " + nombreTipo(derecho));

        return TipoDato.DESCONOCIDO;
    }

    //Cambiar emitir
    public void emitirAsignacion(RegistroSemantico destino, RegistroSemantico expresion, int linea) {

        if (validarAsignacion(destino, expresion, linea)) {

            emitir(expresion.getCodigo() + "MOV " + destino.getDireccion() + ", " +
            obtenerFuente(expresion) + "\n");

        }

    }

    //Cambiar emitir
    public void emitirIncremento(RegistroSemantico destino, boolean incrementar) {

        emitir("LOAD R1, " + destino.getDireccion() + "\n" + (incrementar ? "ADD" : "SUB") +
        " R1, 1\n" + "STORE " + destino.getDireccion() + ", R1\n");

    }

    //Cambiar emitir
    public void emitirPrint(List<RegistroSemantico> expresiones) {

        if (expresiones == null) {
            return;
        }

        for (RegistroSemantico expresion : expresiones) {
            emitir(expresion.getCodigo() + "PRINT " + obtenerFuente(expresion) + "\n");
        }

    }

    //Cambiar nombre Principal (main?)
    public void iniciarPrincipal() {
        enPrincipal = true;
    }

    public void iniciarIf() {

        String salida = nuevaEtiqueta() + "_IF";
        String elseLabel = nuevaEtiqueta() + "_IF";
        RegistroSemantico registro = RegistroSemantico.registro("RS_IF", TipoDato.DESCONOCIDO, "");

        registro.setExitLabel(salida);
        registro.setTestLabel(elseLabel);

        pila.hacerPush(registro);
        controles.push(new Control("if", salida, elseLabel, null));

    }

    public void testIf(RegistroSemantico condicion) {

        Control control = controles.peek();

        if (control != null && "if".equals(control.clase)) {

            emitir(condicion.getCodigo() + "JZ " + obtenerFuente(condicion) + ", " + control.prueba + "\n");
        
        }
    }


    public void iniciarElse() {

        Control control = controles.peek();

        if (control != null && "if".equals(control.clase)) {

            control.tieneElse = true;
            emitir("JMP " + control.salida + "\n" + control.prueba + ":\n");
            
        }
    }


    public void finalizarIf() {

        Control control = controles.pop();

        if (control.tieneElse) {
            emitir(control.salida + ":\n");
        } else {
            emitir(control.prueba + ":\n");
        }

        pila.hacerPop();
    }


    public void iniciarWhile() {

        String prueba = nuevaEtiqueta() + "_WHILE";
        String salida = nuevaEtiqueta() + "_EXIT";
        RegistroSemantico registro = RegistroSemantico.registro("RS_WHILE", TipoDato.DESCONOCIDO, "");
        
        registro.setExitLabel(salida);
        registro.setTestLabel(prueba);

        pila.hacerPush(registro);
        Control control = new Control("while", salida, prueba, prueba);

        controles.push(control);
        emitir(prueba + ":\n");

    }

    public void testWhile(RegistroSemantico condicion) {

        Control control = controlActual("while");

        if (control != null) {

            emitir(condicion.getCodigo() + "JZ " + obtenerFuente(condicion)  + ", " + control.salida + "\n");
        
        }
    }


    public void finalizarWhile() {

        Control control = controles.pop();

        emitir("JMP " + control.prueba + "\n" + control.salida + ":\n");

        pila.hacerPop();
    }


    public void iniciarFor() {

        String salida = nuevaEtiqueta() + "_EXIT";
        String prueba = nuevaEtiqueta() + "_TEST";
        String actualizar = nuevaEtiqueta() + "_UPDATE";
        RegistroSemantico registro = RegistroSemantico.registro("RS_FOR", TipoDato.DESCONOCIDO, "");
        
        registro.setExitLabel(salida);
        registro.setTestLabel(prueba);
        registro.setLabelActualizado(actualizar);

        pila.hacerPush(registro);
        controles.push(new Control("for", salida, prueba, actualizar));

    }


    public void exp1For() {

        Control control = controlActual("for");

        if (control != null) {
            emitir(control.prueba + ":\n");
        }
    }

    public void exp2For(RegistroSemantico condicion) {

        Control control = controlActual("for");

        if (control != null) {
            emitir(condicion.getCodigo() + "JZ " + obtenerFuente(condicion) + ", " + control.salida + "\n");
            capturandoActualizacion = true;
        }
    }


    public void exp3For() {

        Control control = controlActual("for");

        if (control != null) {
            control.codigoActualizacion = codigoCapturado.toString();
            codigoCapturado = new StringBuilder();
            capturandoActualizacion = false;
        }
    }

    public void finalizarFor() {

        Control control = controles.pop();
        //cambiar nombre de emitir?
        emitir(control.actualizar + ":\n" + control.codigoActualizacion + "JMP " + control.prueba + "\n" + control.salida + ":\n");
        pila.hacerPop();

    }


    private StringBuilder codigoCapturado = new StringBuilder();

    //Explicacion breve de la funcion
    public void validarBreakContinue(boolean continuar, int linea) {

        for (Control control : controles) {

            if ("while".equals(control.clase) || "for".equals(control.clase)) {

                if (continuar) {
                    emitir("JMP " + ("for".equals(control.clase) ? control.actualizar : control.prueba) + "\n");
                } else {
                    emitir("JMP " + control.salida + "\n");
                }

                return;
            }
        }

        agregarError(linea, (continuar ? "continue" : "break") + " solo se permite dentro de un ciclo");
    }

    public void recuerdaTipo(TipoDato tipo) {
        pila.hacerPush(RegistroSemantico.registro("RS_Tipo", tipo, ""));
    }

    public void recuerdaId(String nombre) {
        pila.hacerPush(RegistroSemantico.registro("RS_ID", TipoDato.DESCONOCIDO, nombre));
    }

    //Cambiar nombre
    public void empilar(RegistroSemantico registro) {
        pila.hacerPush(registro);
    }

    public void agregarError(int linea, String mensaje) {
        errores.add("Linea " + linea + ": " + mensaje);
    }

    public List<String> getErrores() {
        return new ArrayList<>(errores);
    }

    //Explicacion breve de la funcion
    public String getCodigoGenerado() {

        StringBuilder datos = new StringBuilder(codigoGlobal);
        String codigo = codigoInicializacionGlobal.toString() + codigoPrincipal;

        java.util.regex.Matcher encontrados = java.util.regex.Pattern.compile("__T[0-9]+").matcher(codigo);
        java.util.Set<String> temporalesUsados = new java.util.LinkedHashSet<>();

        while (encontrados.find()) {
            temporalesUsados.add(encontrados.group());
        }

        for (String temporal : temporalesUsados) {
            datos.append(temporal).append(": .WORD 0\n");
        }

        return ".DATA\n" + datos + ".CODE\nMAIN:\n" + codigoInicializacionGlobal + codigoPrincipal + "HALT\n";

    }

    //Explicacion breve de la funcion
    public String getTablaSimbolosTexto() {
        
        StringBuilder texto = new StringBuilder("Nombre | Tipo | Categoria | Ambito\n");

        for (Simbolo simbolo : tabla.getSimbolos()) {

            texto.append(simbolo.getNombre()).append(" | ") .append(nombreTipo(simbolo.getTipo()))
            .append(" | ").append(simbolo.getCategoria()).append(" | ").append(simbolo.getAmbito());

            if ("funcion".equals(simbolo.getCategoria())) {
                texto.append(" (").append(String.join(", ", tiposParametros(simbolo))).append(")");
            }

            texto.append('\n');
        }

        return texto.toString();
    }

    //Explicacion breve de la funcion
    private static List<String> tiposParametros(Simbolo simbolo) {

        List<String> tipos = new ArrayList<>();

        for (TipoDato tipo : simbolo.getParametros()) {
            tipos.add(nombreTipo(tipo));
        }

        return tipos;

    }

    //Explicacion breve de la funcion
    private void emitir(String codigo) {

        if (!enPrincipal) {
            return;
        }

        if (capturandoActualizacion) {
            codigoCapturado.append(codigo);
        } else {
            codigoPrincipal.append(codigo);
        }

    }


    //Explicacion breve de la funcion
    private Control controlActual(String tipo) {

        for (Control control : controles) {

            if (tipo.equals(control.clase)) {
                return control;
            }
        }

        return null;
    }

    //Explicacion breve de la funcion
    private String nuevoTemporal() {
        return "__T" + (++siguienteTemporal);
    }

    private String nuevaEtiqueta() {
        return "L" + (++siguienteEtiqueta);
    }

    //Explicacion breve de la funcion
    private static String obtenerFuente(RegistroSemantico registro) {

        if (!registro.esConocido()) {
            return registro.getDireccion();
        }

        if (registro.getTipo() == TipoDato.CADENA) {
            return "\"" + registro.getValor() + "\"";
        }

        return String.valueOf(registro.getValor());
    }

    //Explicacion breve de la funcion
    private static List<String> fuentes(List<RegistroSemantico> registros) {

        List<String> resultado = new ArrayList<>();

        for (RegistroSemantico registro : registros) {
            resultado.add(obtenerFuente(registro));
        }

        return resultado;

    }

    //Explicacion breve de la funcion
    private static String directiva(TipoDato tipo) {

        switch (tipo) {
            case FLOTANTE: return "REAL";
            case CADENA: return "BYTE";
            default: return "WORD";
        }

    }

    //Explicacion breve de la funcion
    private static String opcode(String operador) {

        switch (operador) {
            case "+": return "ADD";
            case "-": return "SUB";
            case "*": return "MUL";
            case "/": return "DIV";
            case "%": return "MOD";
            case "==": return "CMPEQ";
            case "!=": return "CMPNE";
            case "<": return "CMPLT";
            case ">": return "CMPGT";
            case "<=": return "CMPLE";
            case ">=": return "CMPGE";
            case "and": return "AND";
            case "or": return "OR";
            default: return operador.toUpperCase();
        }

    }

    //Explicacion breve de la funcion
    private static boolean tiposNumericos(TipoDato izquierdo, TipoDato derecho) {

        return (izquierdo == TipoDato.ENTERO || izquierdo == TipoDato.FLOTANTE) && 
        (derecho == TipoDato.ENTERO || derecho == TipoDato.FLOTANTE);

    }

    //Explicacion breve de la funcion
    private static boolean tiposCompatibles(TipoDato esperado, TipoDato actual) {

        return esperado == actual || (esperado == TipoDato.FLOTANTE && actual == TipoDato.ENTERO);

    }

    //Explicacion breve de la funcion
    private static Object calcular(Object izquierdo, Object derecho, String operador) {

        if (izquierdo instanceof Number && derecho instanceof Number) {

            double a = ((Number) izquierdo).doubleValue();
            double b = ((Number) derecho).doubleValue();
            boolean flotante = izquierdo instanceof Double || derecho instanceof Double;

            switch (operador) {
                case "+": return numero(a + b, flotante);
                case "-": return numero(a - b, flotante);
                case "*": return numero(a * b, flotante);
                case "/":
                    if (b == 0) throw new ArithmeticException();
                    return flotante ? a / b : (long) a / (long) b;
                case "%":
                    if (b == 0) throw new ArithmeticException();
                    return flotante ? a % b : (long) a % (long) b;
                case "==": return a == b;
                case "!=": return a != b;
                case "<": return a < b;
                case ">": return a > b;
                case "<=": return a <= b;
                case ">=": return a >= b;
            }

        }

        if (izquierdo instanceof Boolean && derecho instanceof Boolean) {

            boolean a = (Boolean) izquierdo;
            boolean b = (Boolean) derecho;

            switch (operador) {
                case "and": return a && b;
                case "or": return a || b;
                case "==": return a == b;
                case "!=": return a != b;
            }
        }

        if ("==".equals(operador)) 
            return izquierdo.equals(derecho);

        if ("!=".equals(operador)) 
            return !izquierdo.equals(derecho);

        if (izquierdo instanceof String && derecho instanceof String) {

            int comparacion = ((String) izquierdo).compareTo((String) derecho);

            switch (operador) {
                case "<": return comparacion < 0;
                case ">": return comparacion > 0;
                case "<=": return comparacion <= 0;
                case ">=": return comparacion >= 0;
            }

        }

        return izquierdo.toString() + operador + derecho.toString();

    }

    //Explicacion breve de la funcion
    private static Number numero(double valor, boolean flotante) {

        if (flotante) {
            return Double.valueOf(valor);
        }

        return Long.valueOf((long) valor);
    }

    //Explicacion breve de la funcion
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
