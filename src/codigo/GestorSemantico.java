package codigo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

//Acciones semanticas de la traduccion dirigida por sintaxis.
//
//El parser (Sintax.cup) llama a estas funciones cuando reduce una produccion.
//Cada accion trabaja con la pila semantica: empila registros semanticos (RS)
//o los saca para validar la semantica y generar el codigo ensamblador.
//
//Ejemplo con  x = a + 2;
//  recuerdaVariable(x)    push RS_DO(x)
//  recuerdaVariable(a)    push RS_DO(a)
//  valorDeDestino()       (a se usa como valor)
//  recuerdaConstante(2)   push RS_DO(2)
//  recuerdaOperador(+)    push RS_Operador(+)
//  evalBinary()           pop +, pop 2, pop a  -> genera el codigo -> push RS_DO(temporal)
//  emitirAsignacion()     pop temporal, pop x  -> valida tipos y genera  x = temporal
public class GestorSemantico {

    private static class ErrorSemantico {

        private final int linea;
        private final String mensaje;

        private ErrorSemantico(int linea, String mensaje) {
            this.linea = linea;
            this.mensaje = mensaje;
        }

    }

    private final TablaSimbolos tabla = new TablaSimbolos();
    private final PilaSemantica pila = new PilaSemantica();
    private final GeneradorCodigo generador = new GeneradorCodigo();
    private final List<ErrorSemantico> errores = new ArrayList<>();

    //Funcion que se esta analizando (null en las declaraciones globales y en el main)
    private Simbolo funcionActual;
    private boolean enPrincipal;

    //Nombres no declarados que ya se reportaron en la funcion (o main) actual,
    //para no repetir el mismo error cada vez que se usa la variable
    private final Set<String> noDeclaradosReportados = new HashSet<>();

    public GestorSemantico() {
        tabla.iniciar();
    }

    public TablaSimbolos getTabla() {
        return tabla;
    }

    public PilaSemantica getPila() {
        return pila;
    }

    public void setCodigoFuente(String codigo) {
        generador.setCodigoFuente(codigo);
    }

    // ======================================================================
    //  Ambitos
    // ======================================================================

    public void entrarAlcanceBloque() {
        tabla.entrarAlcance(nombreAmbitoLocal());
    }

    public void salirAlcance() {
        tabla.salirAlcance();
    }

    private String nombreAmbitoLocal() {

        if (funcionActual != null) {
            return "local de " + funcionActual.getNombre();
        }

        return enPrincipal ? "main" : "global";

    }

    // ======================================================================
    //  Declaraciones (recuerda_tipo, recuerda_id, insertar_TS)
    // ======================================================================

    public void recuerdaTipo(TipoDato tipo) {
        pila.hacerPush(RegistroSemantico.registro("RS_Tipo", tipo, null));
    }

    public void recuerdaId(String nombre, int linea) {

        RegistroSemantico id = RegistroSemantico.registro("RS_ID", TipoDato.DESCONOCIDO, nombre);
        id.setLinea(linea);
        pila.hacerPush(id);

    }

    //Saca de la pila los RS_ID hasta encontrar el RS_Tipo y declara cada
    //identificador en la tabla de simbolos con ese tipo
    private List<Simbolo> insertarTS(String categoria) {

        List<RegistroSemantico> identificadores = new ArrayList<>();

        while (!pila.estaVacia() && "RS_ID".equals(pila.topePila().getClase())) {
            identificadores.add(0, pila.hacerPop());
        }

        RegistroSemantico tipo = pila.hacerPop(); //RS_Tipo
        List<Simbolo> declarados = new ArrayList<>();

        for (RegistroSemantico identificador : identificadores) {

            Simbolo simbolo = declarar(identificador.getDireccion(), categoria, tipo.getTipo(), identificador.getLinea());

            if (simbolo != null) {
                declarados.add(simbolo);
            }

        }

        return declarados;

    }

    //Declara un simbolo en el ambito actual. Regresa null si ya existia (doble declaracion)
    private Simbolo declarar(String nombre, String categoria, TipoDato tipo, int linea) {

        if (!esNombreValido(nombre)) {
            return null; //ya se reporto como error lexico
        }

        Simbolo previo = tabla.buscarLocal(nombre);

        //Dentro de una funcion (o del main) tampoco se puede repetir el nombre de
        //un parametro o de una variable local de un bloque de afuera
        if (previo == null && !tabla.estaEnAlcanceGlobal()) {
            previo = tabla.buscarEnAlcancesLocales(nombre);
        }

        if (previo != null) {
            agregarError(linea, "doble declaracion de '" + nombre + "': ya fue declarado como "
                    + previo.getCategoria() + " (" + previo.getAmbito() + ") en la linea " + previo.getLinea());
            return null;
        }

        Simbolo simbolo = new Simbolo(nombre, categoria, tipo, linea, tabla.getAmbitoActual());
        tabla.declarar(simbolo);
        return simbolo;

    }

    //var x: tipo;   var x: tipo = expresion;   const x: tipo = expresion;
    public void declararVariable(String nombre, TipoDato tipo, int linea, boolean constante, boolean conInicializador) {

        RegistroSemantico inicial = conInicializador ? pila.hacerPop() : null;

        recuerdaTipo(tipo);
        recuerdaId(nombre, linea);
        List<Simbolo> declarados = insertarTS(constante ? "constante" : "variable");

        if (declarados.isEmpty()) {
            return;
        }

        Simbolo simbolo = declarados.get(0);
        simbolo.setConstante(constante);

        boolean inicialValido = inicial != null && !inicial.esDesconocido();

        if (inicialValido && !compatibles(tipo, inicial.getTipo())) {
            agregarError(linea, "no se puede inicializar " + (constante ? "la constante '" : "la variable '") + nombre
                    + "' de tipo " + nombreTipo(tipo) + " con un valor de tipo " + nombreTipo(inicial.getTipo()));
            inicialValido = false;
        }

        Object valorConocido = inicialValido && inicial.esConocido() ? convertir(tipo, inicial.getValor()) : null;

        //Constant folding: el valor de una constante se guarda para usarlo al compilar
        if (constante && valorConocido != null) {
            simbolo.setValor(valorConocido);
        }

        //Traduccion. Una global con valor conocido queda con ese valor en el segmento de
        //datos; las demas se inicializan con codigo (las del main y las funciones en 0)
        boolean global = tabla.estaEnAlcanceGlobal();
        boolean conCodigo = inicialValido ? (!global || valorConocido == null) : !global;

        if (conCodigo) {
            generador.marcarLinea(linea);
        }

        generador.declararVariable(simbolo, global ? valorConocido : null,
                (constante ? "const " : "var ") + nombre + ": " + nombreTipo(tipo) + " (" + simbolo.getAmbito() + ")");

        if (conCodigo && inicialValido) {
            generador.asignar(variable(simbolo), inicial);
        } else if (conCodigo) {
            generador.asignarCero(simbolo);
        }

    }

    //var a: array[tipo, tamano];  (el tamano ya esta en la pila)
    public void declararArreglo(String nombre, TipoDato tipoElemento, int linea) {

        RegistroSemantico tamano = pila.hacerPop();

        recuerdaTipo(TipoDato.ARREGLO);
        recuerdaId(nombre, linea);
        List<Simbolo> declarados = insertarTS("arreglo");

        if (declarados.isEmpty()) {
            return;
        }

        Simbolo simbolo = declarados.get(0);
        simbolo.setTipoElemento(tipoElemento);
        int cantidad = 1;

        if (!tamano.esDesconocido()) {

            if (tamano.getTipo() != TipoDato.ENTERO || !tamano.esConocido()) {
                agregarError(linea, "el tamano del arreglo '" + nombre + "' debe ser un numero entero o una constante int");
            } else {

                long valor = ((Number) tamano.getValor()).longValue();

                if (valor <= 0) {
                    agregarError(linea, "el tamano del arreglo '" + nombre + "' debe ser mayor que 0 y es " + valor);
                } else {
                    cantidad = (int) valor;
                }

            }

        }

        simbolo.setTamano(cantidad);

        if (!tabla.estaEnAlcanceGlobal()) {
            generador.marcarLinea(linea);
        }

        generador.declararArreglo(simbolo, "var " + nombre + ": array[" + nombreTipo(tipoElemento) + ", "
                + cantidad + "] (" + simbolo.getAmbito() + ")");

        if (!tabla.estaEnAlcanceGlobal()) {
            generador.limpiarArreglo(simbolo);
        }

    }

    // ======================================================================
    //  Funciones y main
    // ======================================================================

    //function nombre(  -> se declara la funcion y se abre el ambito de sus parametros
    public void iniciarFuncion(String nombre, int linea) {

        tabla.salirHastaGlobal();
        enPrincipal = false;
        noDeclaradosReportados.clear();

        Simbolo funcion = new Simbolo(nombre, "funcion", TipoDato.DESCONOCIDO, linea, "global");
        Simbolo previo = esNombreValido(nombre) ? tabla.buscarGlobal(nombre) : null;

        if (previo != null) {
            agregarError(linea, "doble declaracion de '" + nombre + "': ya fue declarado como "
                    + previo.getCategoria() + " (" + previo.getAmbito() + ") en la linea " + previo.getLinea());
        } else if (esNombreValido(nombre)) {
            tabla.declararGlobal(funcion);
        }

        //Aunque este repetida se analiza igual (sus parametros y su cuerpo)
        funcionActual = funcion;
        generador.iniciarFuncion(funcion);
        tabla.entrarAlcance("parametros de " + nombre);

    }

    public void declararParametro(String nombre, TipoDato tipo, int linea) {

        recuerdaTipo(tipo);
        recuerdaId(nombre, linea);
        List<Simbolo> declarados = insertarTS("parametro");

        if (funcionActual != null) {
            funcionActual.agregarParametro(tipo);
        }

        if (!declarados.isEmpty()) {
            generador.declararParametro(declarados.get(0));
        } else {
            //Parametro repetido: igual ocupa su espacio para que los demas queden bien
            generador.declararParametro(new Simbolo(nombre, "parametro", tipo, linea, ""));
        }

    }

    public void definirRetornoFuncion(TipoDato tipo) {

        if (funcionActual != null) {
            funcionActual.setTipo(tipo);
        }

    }

    public void finalizarFuncion() {

        generador.finalizarFuncion();
        funcionActual = null;
        tabla.salirHastaGlobal();

    }

    public void iniciarPrincipal() {

        tabla.salirHastaGlobal();
        funcionActual = null;
        enPrincipal = true;
        noDeclaradosReportados.clear();
        generador.setContexto(GeneradorCodigo.Contexto.MAIN);

    }

    //return;   return expresion;
    public void validarRetorno(boolean conValor, int linea) {

        RegistroSemantico valor = conValor ? pila.hacerPop() : null;

        if (funcionActual != null) {

            String nombre = funcionActual.getNombre();
            TipoDato esperado = funcionActual.getTipo();

            if (esperado == TipoDato.VOID && conValor) {
                agregarError(linea, "la funcion '" + nombre + "' es void, no puede retornar un valor");
                return;
            }

            if (esperado != TipoDato.VOID && esperado != TipoDato.DESCONOCIDO && !conValor) {
                agregarError(linea, "la funcion '" + nombre + "' debe retornar un valor de tipo " + nombreTipo(esperado));
                return;
            }

            if (conValor && (valor.esDesconocido() || esperado == TipoDato.DESCONOCIDO)) {
                return;
            }

            if (conValor && !compatibles(esperado, valor.getTipo())) {
                agregarError(linea, "la funcion '" + nombre + "' debe retornar " + nombreTipo(esperado)
                        + " y se esta retornando " + nombreTipo(valor.getTipo()));
                return;
            }

            generador.marcarLinea(linea);
            generador.retornar(valor);

        } else if (enPrincipal) {

            if (conValor) {
                agregarError(linea, "el main no puede retornar un valor (use solo 'return;')");
                return;
            }

            generador.marcarLinea(linea);
            generador.terminarPrograma();

        }

    }

    // ======================================================================
    //  Expresiones
    // ======================================================================

    //recuerda_constante: push RS_DO con el valor del literal
    public void recuerdaConstante(TipoDato tipo, String lexema, int linea) {

        Object valor;

        try {

            switch (tipo) {

                case ENTERO:
                    long numero;
                    if (lexema.startsWith("0x") || lexema.startsWith("0X")) {
                        numero = Long.parseLong(lexema.substring(2), 16);
                    } else if (lexema.length() > 1 && lexema.startsWith("0")) {
                        numero = Long.parseLong(lexema.substring(1), 8);
                    } else {
                        numero = Long.parseLong(lexema);
                    }
                    if (numero > Short.MAX_VALUE) {
                        agregarError(linea, "el numero " + lexema + " no cabe en un int (de -32768 a 32767)");
                        pila.hacerPush(RegistroSemantico.desconocido());
                        return;
                    }
                    valor = numero;
                    break;

                case FLOTANTE:
                    valor = Double.parseDouble(lexema);
                    break;

                case BOOLEANO:
                    valor = Boolean.valueOf(lexema);
                    break;

                default: //CADENA: se quitan las comillas
                    String texto = lexema.startsWith("\"") ? lexema.substring(1) : lexema;
                    valor = texto.endsWith("\"") ? texto.substring(0, texto.length() - 1) : texto;
                    break;

            }

        } catch (NumberFormatException ex) {

            //Numero mal formado (0x, 089, ...): ya se reporto como error lexico
            pila.hacerPush(RegistroSemantico.desconocido());
            return;

        }

        pila.hacerPush(RegistroSemantico.constante(tipo, valor));

    }

    //recuerda_variable: push RS_DO de la variable (todavia no se sabe si se va a leer o a asignar)
    public void recuerdaVariable(String nombre, int linea) {

        Simbolo simbolo = buscarVariable(nombre, linea);

        if (simbolo == null) {
            pila.hacerPush(RegistroSemantico.desconocido());
            return;
        }

        RegistroSemantico registro = variable(simbolo);
        registro.setLinea(linea);
        pila.hacerPush(registro);

    }

    //a[expresion]: pop del indice, push RS_DO del elemento
    public void recuerdaElemento(String nombre, int linea) {

        RegistroSemantico indice = pila.hacerPop();
        Simbolo simbolo = buscarVariable(nombre, linea);

        if (simbolo == null) {
            pila.hacerPush(RegistroSemantico.desconocido());
            return;
        }

        if (!simbolo.esArreglo()) {
            agregarError(linea, "'" + nombre + "' no es un arreglo, no se puede usar con [ ]");
            pila.hacerPush(RegistroSemantico.desconocido());
            return;
        }

        if (!indice.esDesconocido()) {

            if (indice.getTipo() != TipoDato.ENTERO) {
                agregarError(linea, "el indice del arreglo '" + nombre + "' debe ser int y es " + nombreTipo(indice.getTipo()));
                indice = RegistroSemantico.desconocido();
            } else if (indice.esConocido()) {

                long posicion = ((Number) indice.getValor()).longValue();

                if (posicion < 0 || posicion >= simbolo.getTamano()) {
                    agregarError(linea, "el indice " + posicion + " esta fuera del arreglo '" + nombre
                            + "' (va de 0 a " + (simbolo.getTamano() - 1) + ")");
                }

            }

        }

        RegistroSemantico elemento = RegistroSemantico.direccion(simbolo.getTipoElemento(), simbolo.getEtiqueta());
        elemento.setSimbolo(simbolo);
        elemento.setIndice(indice);
        elemento.setLinea(linea);
        pila.hacerPush(elemento);

    }

    //La variable que esta en el tope se usa como valor dentro de una expresion
    public void valorDeDestino(int linea) {

        RegistroSemantico registro = pila.hacerPop();
        Simbolo simbolo = registro.getSimbolo();

        if (registro.esDesconocido() || simbolo == null) {
            pila.hacerPush(registro);
            return;
        }

        //Elemento de arreglo: se copia a un temporal
        if (registro.getIndice() != null) {

            if (registro.getIndice().esDesconocido()) {
                pila.hacerPush(RegistroSemantico.direccion(registro.getTipo(), null));
                return;
            }

            generador.marcarLinea(linea);
            pila.hacerPush(generador.leerElemento(registro));
            return;

        }

        //Constant folding: una constante con valor conocido se usa como su valor
        if (simbolo.esConstante() && simbolo.getValor() != null) {
            pila.hacerPush(RegistroSemantico.constante(simbolo.getTipo(), simbolo.getValor()));
            return;
        }

        pila.hacerPush(registro);

    }

    //recuerda_operador: push RS_Operador
    public void recuerdaOperador(String operador) {
        pila.hacerPush(RegistroSemantico.registro("RS_Operador", TipoDato.DESCONOCIDO, operador));
    }

    //eval_binary: pop operador, pop operando derecho, pop operando izquierdo.
    //Si los dos se conocen se calcula en compilacion (constant folding),
    //si no se genera el codigo y se empila el temporal con el resultado
    public void evalBinary(int linea) {

        String operador = pila.hacerPop().getDireccion();
        RegistroSemantico derecho = pila.hacerPop();
        RegistroSemantico izquierdo = pila.hacerPop();

        TipoDato tipo = operar(izquierdo.getTipo(), derecho.getTipo(), operador, linea);

        if (tipo == TipoDato.DESCONOCIDO) {
            pila.hacerPush(RegistroSemantico.desconocido());
            return;
        }

        boolean division = "/".equals(operador) || "%".equals(operador);

        if (izquierdo.esConocido() && derecho.esConocido()) {

            if (division && esCero(derecho.getValor())) {
                agregarError(linea, "division entre cero en una expresion constante");
                pila.hacerPush(RegistroSemantico.desconocido());
                return;
            }

            pila.hacerPush(RegistroSemantico.constante(tipo, calcular(izquierdo.getValor(), derecho.getValor(), operador, tipo)));
            return;

        }

        if (division && derecho.esConocido() && esCero(derecho.getValor())) {
            agregarError(linea, "division entre cero");
            pila.hacerPush(RegistroSemantico.desconocido());
            return;
        }

        generador.marcarLinea(linea);
        pila.hacerPush(generador.operacionBinaria(operador, izquierdo, derecho, tipo));

    }

    //not expresion
    public void negar(int linea) {

        RegistroSemantico expresion = pila.hacerPop();

        if (expresion.esDesconocido()) {
            pila.hacerPush(expresion);
            return;
        }

        if (expresion.getTipo() != TipoDato.BOOLEANO) {
            agregarError(linea, "el operador 'not' necesita un bool y se encontro " + nombreTipo(expresion.getTipo()));
            pila.hacerPush(RegistroSemantico.desconocido());
            return;
        }

        if (expresion.esConocido()) {
            pila.hacerPush(RegistroSemantico.constante(TipoDato.BOOLEANO, !Boolean.TRUE.equals(expresion.getValor())));
            return;
        }

        generador.marcarLinea(linea);
        pila.hacerPush(generador.negacionLogica(expresion));

    }

    //- expresion
    public void negarNumero(int linea) {

        RegistroSemantico expresion = pila.hacerPop();

        if (expresion.esDesconocido()) {
            pila.hacerPush(expresion);
            return;
        }

        if (expresion.getTipo() != TipoDato.ENTERO && expresion.getTipo() != TipoDato.FLOTANTE) {
            agregarError(linea, "el operador '-' necesita un int o un float y se encontro " + nombreTipo(expresion.getTipo()));
            pila.hacerPush(RegistroSemantico.desconocido());
            return;
        }

        if (expresion.esConocido()) {

            Object valor = expresion.getTipo() == TipoDato.FLOTANTE
                    ? (Object) (-((Number) expresion.getValor()).doubleValue())
                    : (Object) GeneradorCodigo.int16(-((Number) expresion.getValor()).longValue());

            pila.hacerPush(RegistroSemantico.constante(expresion.getTipo(), valor));
            return;

        }

        generador.marcarLinea(linea);
        pila.hacerPush(generador.negacionNumerica(expresion));

    }

    //Revisa que el operador se pueda aplicar a esos tipos y regresa el tipo del resultado
    private TipoDato operar(TipoDato izquierdo, TipoDato derecho, String operador, int linea) {

        if (izquierdo == TipoDato.DESCONOCIDO || derecho == TipoDato.DESCONOCIDO) {
            return TipoDato.DESCONOCIDO;
        }

        switch (operador) {

            case "or":
            case "and":
                if (izquierdo == TipoDato.BOOLEANO && derecho == TipoDato.BOOLEANO) {
                    return TipoDato.BOOLEANO;
                }
                break;

            case "==":
            case "!=":
                if ((izquierdo == derecho && izquierdo != TipoDato.ARREGLO && izquierdo != TipoDato.VOID)
                        || tiposNumericos(izquierdo, derecho)) {
                    return TipoDato.BOOLEANO;
                }
                break;

            case "<":
            case ">":
            case "<=":
            case ">=":
                if (tiposNumericos(izquierdo, derecho)) {
                    return TipoDato.BOOLEANO;
                }
                break;

            default: // + - * / %
                if (tiposNumericos(izquierdo, derecho)) {
                    return izquierdo == TipoDato.FLOTANTE || derecho == TipoDato.FLOTANTE
                            ? TipoDato.FLOTANTE : TipoDato.ENTERO;
                }
                break;

        }

        agregarError(linea, "el operador '" + operador + "' no se puede usar entre " + nombreTipo(izquierdo)
                + " y " + nombreTipo(derecho));

        return TipoDato.DESCONOCIDO;

    }

    // ======================================================================
    //  Llamadas a funciones
    // ======================================================================

    //nombre(arg1, ..., argN): los argumentos ya estan en la pila
    public void resolverLlamada(String nombre, int cantidad, int linea) {

        List<RegistroSemantico> argumentos = new ArrayList<>();

        for (int i = 0; i < cantidad; i++) {
            argumentos.add(0, pila.hacerPop());
        }

        if (!esNombreValido(nombre)) {
            pila.hacerPush(RegistroSemantico.desconocido());
            return;
        }

        Simbolo simbolo = tabla.buscar(nombre);

        if (simbolo == null) {

            if (noDeclaradosReportados.add(nombre + "()")) {
                agregarError(linea, "la funcion '" + nombre + "' no ha sido declarada");
            }

            pila.hacerPush(RegistroSemantico.desconocido());
            return;

        }

        if (!simbolo.esFuncion()) {
            agregarError(linea, "'" + nombre + "' no es una funcion, es " + articulo(simbolo.getCategoria())
                    + " de tipo " + nombreTipo(simbolo.getTipo()));
            pila.hacerPush(RegistroSemantico.desconocido());
            return;
        }

        List<TipoDato> parametros = simbolo.getParametros();
        boolean valida = true;

        if (argumentos.size() != parametros.size()) {
            agregarError(linea, "la funcion '" + nombre + "' espera " + parametros.size() + " parametro(s) y se le enviaron "
                    + argumentos.size());
            valida = false;
        }

        for (int i = 0; i < Math.min(argumentos.size(), parametros.size()); i++) {

            RegistroSemantico argumento = argumentos.get(i);

            if (argumento.esDesconocido()) {
                valida = false;
            } else if (!compatibles(parametros.get(i), argumento.getTipo())) {
                agregarError(linea, "el parametro " + (i + 1) + " de la funcion '" + nombre + "' debe ser "
                        + nombreTipo(parametros.get(i)) + " y se envio " + nombreTipo(argumento.getTipo()));
                valida = false;
            }

        }

        if (!valida) {
            //Se sigue con el tipo de retorno para no causar errores en cascada
            pila.hacerPush(RegistroSemantico.direccion(simbolo.getTipo(), null));
            return;
        }

        generador.marcarLinea(linea);
        pila.hacerPush(generador.llamar(simbolo, argumentos));

    }

    //Llamada usada como instruccion (sin usar su resultado)
    public void descartarResultado() {
        pila.hacerPop();
    }

    // ======================================================================
    //  Instrucciones
    // ======================================================================

    //destino = expresion
    public void emitirAsignacion(int linea) {

        RegistroSemantico valor = pila.hacerPop();
        RegistroSemantico destino = pila.hacerPop();

        if (destino.esDesconocido() || valor.esDesconocido() || !esModificable(destino, linea)) {
            return;
        }

        if (!compatibles(destino.getTipo(), valor.getTipo())) {
            agregarError(linea, "no se puede asignar un valor de tipo " + nombreTipo(valor.getTipo()) + " a '"
                    + nombreDestino(destino) + "', que es de tipo " + nombreTipo(destino.getTipo()));
            return;
        }

        generador.marcarLinea(linea);
        generador.asignar(destino, valor);

    }

    //destino++   destino--
    public void emitirIncremento(boolean incrementar, int linea) {

        RegistroSemantico destino = pila.hacerPop();

        if (destino.esDesconocido() || !esModificable(destino, linea)) {
            return;
        }

        if (destino.getTipo() != TipoDato.ENTERO && destino.getTipo() != TipoDato.FLOTANTE) {
            agregarError(linea, "el operador '" + (incrementar ? "++" : "--") + "' solo se puede usar con int o float y '"
                    + nombreDestino(destino) + "' es de tipo " + nombreTipo(destino.getTipo()));
            return;
        }

        generador.marcarLinea(linea);
        generador.incrementar(destino, incrementar);

    }

    //print(expr1, ..., exprN)
    public void emitirPrint(int cantidad, int linea) {

        List<RegistroSemantico> valores = new ArrayList<>();

        for (int i = 0; i < cantidad; i++) {
            valores.add(0, pila.hacerPop());
        }

        boolean valido = true;

        for (RegistroSemantico valor : valores) {

            if (valor.esDesconocido()) {
                valido = false;
            } else if (valor.getTipo() == TipoDato.ARREGLO) {
                agregarError(linea, "no se puede imprimir el arreglo completo '" + nombreDestino(valor)
                        + "', hay que imprimir sus elementos (por ejemplo " + nombreDestino(valor) + "[0])");
                valido = false;
            } else if (valor.getTipo() == TipoDato.VOID) {
                agregarError(linea, "no se puede imprimir el resultado de una funcion void");
                valido = false;
            }

        }

        if (valido) {
            generador.marcarLinea(linea);
            generador.imprimir(valores);
        }

    }

    //read()   read(destino)
    public void emitirRead(boolean conDestino, int linea) {

        if (!conDestino) {
            generador.marcarLinea(linea);
            generador.leerLinea();
            return;
        }

        RegistroSemantico destino = pila.hacerPop();

        if (destino.esDesconocido() || !esModificable(destino, linea)) {
            return;
        }

        generador.marcarLinea(linea);
        generador.leer(destino);

    }

    // ======================================================================
    //  If, while y for
    // ======================================================================

    //start_if: push RS_IF con sus etiquetas
    public void startIf(int linea) {

        RegistroSemantico registro = RegistroSemantico.registro("RS_IF", TipoDato.DESCONOCIDO, null);
        registro.setTestLabel(generador.nuevaEtiqueta("SINO"));
        registro.setExitLabel(generador.nuevaEtiqueta("FIN_IF"));
        pila.hacerPush(registro);
        generador.marcarLinea(linea);

    }

    //test_if: pop de la condicion; si es falsa salta a la parte del else
    public void testIF(int linea) {

        RegistroSemantico condicion = pila.hacerPop();
        RegistroSemantico registro = pila.buscar("RS_IF");

        if (registro != null && validarCondicion(condicion, linea, "if")) {
            generador.saltarSiFalso(condicion, registro.getTestLabel());
        }

    }

    //start_else: al terminar el bloque del if se salta al final; aqui empieza el else
    public void startElse() {

        RegistroSemantico registro = pila.buscar("RS_IF");

        if (registro != null) {
            registro.setTieneElse(true);
            generador.saltar(registro.getExitLabel());
            generador.ponerEtiqueta(registro.getTestLabel());
        }

    }

    //end_if: pop RS_IF y se pone la etiqueta del final
    public void endIF() {

        RegistroSemantico registro = pila.hacerPopHasta("RS_IF");

        if (registro != null) {
            generador.ponerEtiqueta(registro.tieneElse() ? registro.getExitLabel() : registro.getTestLabel());
        }

    }

    //start_while: push RS_WHILE y se pone la etiqueta donde se evalua la condicion
    public void startWhile(int linea) {

        RegistroSemantico registro = RegistroSemantico.registro("RS_WHILE", TipoDato.DESCONOCIDO, null);
        registro.setTestLabel(generador.nuevaEtiqueta("WHILE"));
        registro.setExitLabel(generador.nuevaEtiqueta("FIN_WHILE"));
        pila.hacerPush(registro);

        generador.marcarLinea(linea);
        generador.ponerEtiqueta(registro.getTestLabel());

    }

    //test_while: pop de la condicion; si es falsa sale del ciclo
    public void testWhile(int linea) {

        RegistroSemantico condicion = pila.hacerPop();
        RegistroSemantico registro = pila.buscar("RS_WHILE");

        if (registro != null && validarCondicion(condicion, linea, "while")) {
            generador.saltarSiFalso(condicion, registro.getExitLabel());
        }

    }

    //end_while: pop RS_WHILE, se regresa a evaluar la condicion
    public void endWhile() {

        RegistroSemantico registro = pila.hacerPopHasta("RS_WHILE");

        if (registro != null) {
            generador.saltar(registro.getTestLabel());
            generador.ponerEtiqueta(registro.getExitLabel());
        }

    }

    //start_for: push RS_FOR. El for tiene su propio ambito para la variable que declara
    public void startFor(int linea) {

        tabla.entrarAlcance(nombreAmbitoLocal());

        RegistroSemantico registro = RegistroSemantico.registro("RS_FOR", TipoDato.DESCONOCIDO, null);
        registro.setTestLabel(generador.nuevaEtiqueta("FOR"));
        registro.setLabelActualizado(generador.nuevaEtiqueta("ACT_FOR"));
        registro.setExitLabel(generador.nuevaEtiqueta("FIN_FOR"));
        pila.hacerPush(registro);
        generador.marcarLinea(linea);

    }

    //Despues de la inicializacion: etiqueta donde se evalua la condicion
    public void Exp1() {

        RegistroSemantico registro = pila.buscar("RS_FOR");

        if (registro != null) {
            generador.ponerEtiqueta(registro.getTestLabel());
        }

    }

    //Despues de la condicion: si es falsa sale. La actualizacion se escribe antes
    //del cuerpo pero se ejecuta despues, por eso su codigo se guarda aparte
    public void Exp2(int linea) {

        RegistroSemantico condicion = pila.hacerPop();
        RegistroSemantico registro = pila.buscar("RS_FOR");

        if (registro == null) {
            return;
        }

        if (validarCondicion(condicion, linea, "for")) {
            generador.saltarSiFalso(condicion, registro.getExitLabel());
        }

        generador.iniciarCaptura();
        registro.setCapturando(true);

    }

    //Despues de la actualizacion: se guarda su codigo en el RS_FOR
    public void Exp3() {

        RegistroSemantico registro = pila.buscar("RS_FOR");

        if (registro != null && registro.estaCapturando()) {
            registro.setCodigoActualizacion(generador.terminarCaptura());
            registro.setCapturando(false);
        }

    }

    //end_for: pop RS_FOR; actualizacion, regreso a la condicion y etiqueta de salida
    public void endFOR() {

        RegistroSemantico registro = pila.hacerPopHasta("RS_FOR");

        if (registro != null) {

            if (registro.estaCapturando()) {
                registro.setCodigoActualizacion(generador.terminarCaptura());
                registro.setCapturando(false);
            }

            generador.ponerEtiqueta(registro.getLabelActualizado());
            generador.emitirTexto(registro.getCodigoActualizacion());
            generador.saltar(registro.getTestLabel());
            generador.ponerEtiqueta(registro.getExitLabel());

        }

        tabla.salirAlcance();

    }

    //break y continue: se busca en la pila el ciclo mas cercano
    public void validarBreakContinue(boolean continuar, int linea) {

        RegistroSemantico ciclo = pila.buscar("RS_WHILE", "RS_FOR");

        if (ciclo == null) {
            agregarError(linea, "'" + (continuar ? "continue" : "break")
                    + "' solo se puede usar dentro de un ciclo (while o for)");
            return;
        }

        generador.marcarLinea(linea);

        if (!continuar) {
            generador.saltar(ciclo.getExitLabel());
        } else if ("RS_FOR".equals(ciclo.getClase())) {
            generador.saltar(ciclo.getLabelActualizado());
        } else {
            generador.saltar(ciclo.getTestLabel());
        }

    }

    private boolean validarCondicion(RegistroSemantico condicion, int linea, String estructura) {

        if (condicion.esDesconocido()) {
            return false;
        }

        if (condicion.getTipo() != TipoDato.BOOLEANO) {
            agregarError(linea, "la condicion del " + estructura + " debe ser de tipo bool y es de tipo "
                    + nombreTipo(condicion.getTipo()));
            return false;
        }

        return true;

    }

    // ======================================================================
    //  Resultados
    // ======================================================================

    public void agregarError(int linea, String mensaje) {

        for (ErrorSemantico error : errores) {
            if (error.linea == linea && error.mensaje.equals(mensaje)) {
                return;
            }
        }

        errores.add(new ErrorSemantico(linea, mensaje));

    }

    //Errores ordenados por linea
    public List<String> getErrores() {

        List<ErrorSemantico> ordenados = new ArrayList<>(errores);
        ordenados.sort((a, b) -> Integer.compare(a.linea, b.linea));
        List<String> resultado = new ArrayList<>();

        for (ErrorSemantico error : ordenados) {
            resultado.add("Linea " + error.linea + ": " + error.mensaje);
        }

        return resultado;

    }

    public String getCodigoGenerado(String nombrePrograma, String nombreArchivo) {
        return generador.generar(nombrePrograma, nombreArchivo);
    }

    //Contenido de la tabla de simbolos en columnas
    public String getTablaSimbolosTexto() {

        List<String[]> filas = new ArrayList<>();
        filas.add(new String[] {"Nombre", "Categoria", "Tipo", "Ambito", "Linea", "Detalle"});

        for (Simbolo simbolo : tabla.getSimbolos()) {

            String tipo = nombreTipo(simbolo.getTipo());
            String detalle = "";

            if (simbolo.esFuncion()) {

                List<String> parametros = new ArrayList<>();

                for (TipoDato parametro : simbolo.getParametros()) {
                    parametros.add(nombreTipo(parametro));
                }

                detalle = "parametros: (" + String.join(", ", parametros) + ")";

            } else if (simbolo.esArreglo()) {
                tipo = "array[" + nombreTipo(simbolo.getTipoElemento()) + ", " + simbolo.getTamano() + "]";
            } else if (simbolo.esConstante() && simbolo.getValor() != null) {
                detalle = "valor = " + formatoValor(simbolo.getValor());
            }

            filas.add(new String[] {simbolo.getNombre(), simbolo.getCategoria(), tipo, simbolo.getAmbito(),
                String.valueOf(simbolo.getLinea()), detalle});

        }

        int[] anchos = new int[6];

        for (String[] fila : filas) {
            for (int i = 0; i < fila.length; i++) {
                anchos[i] = Math.max(anchos[i], fila[i].length());
            }
        }

        StringBuilder texto = new StringBuilder();

        for (int f = 0; f < filas.size(); f++) {

            StringBuilder linea = new StringBuilder();

            for (int i = 0; i < 6; i++) {
                linea.append(String.format("%-" + (anchos[i] + 3) + "s", filas.get(f)[i]));
            }

            texto.append(linea.toString().replaceAll("\\s+$", "")).append('\n');

            if (f == 0) {

                StringBuilder separador = new StringBuilder();

                for (int i = 0; i < 6; i++) {
                    separador.append(repetir('-', anchos[i])).append("   ");
                }

                texto.append(separador.toString().trim()).append('\n');

            }

        }

        if (filas.size() == 1) {
            texto.append("(la tabla de simbolos esta vacia)\n");
        }

        return texto.toString();

    }

    // ======================================================================
    //  Utilidades
    // ======================================================================

    private Simbolo buscarVariable(String nombre, int linea) {

        if (!esNombreValido(nombre)) {
            return null; //identificador mal formado: ya se reporto como error lexico
        }

        Simbolo simbolo = tabla.buscar(nombre);

        if (simbolo == null) {

            if (noDeclaradosReportados.add(nombre)) {
                agregarError(linea, "la variable '" + nombre + "' no ha sido declarada");
            }

            return null;

        }

        if (simbolo.esFuncion()) {
            agregarError(linea, "'" + nombre + "' es una funcion; para usarla hay que llamarla: " + nombre + "(...)");
            return null;
        }

        return simbolo;

    }

    private static RegistroSemantico variable(Simbolo simbolo) {

        RegistroSemantico registro = RegistroSemantico.direccion(simbolo.getTipo(), simbolo.getEtiqueta());
        registro.setSimbolo(simbolo);
        return registro;

    }

    //Revisa que el destino de una asignacion, ++, -- o read se pueda modificar
    private boolean esModificable(RegistroSemantico destino, int linea) {

        Simbolo simbolo = destino.getSimbolo();

        if (simbolo == null) {
            agregarError(linea, "solo se le puede asignar un valor a una variable");
            return false;
        }

        if (simbolo.esConstante()) {
            agregarError(linea, "no se puede modificar la constante '" + simbolo.getNombre() + "'");
            return false;
        }

        if (simbolo.esArreglo() && destino.getIndice() == null) {
            agregarError(linea, "no se puede asignar el arreglo completo '" + simbolo.getNombre()
                    + "', hay que asignar sus elementos (por ejemplo " + simbolo.getNombre() + "[0])");
            return false;
        }

        if (destino.getIndice() != null && destino.getIndice().esDesconocido()) {
            return false;
        }

        return true;

    }

    private static String nombreDestino(RegistroSemantico registro) {

        Simbolo simbolo = registro.getSimbolo();

        if (simbolo == null) {
            return "?";
        }

        return registro.getIndice() != null ? simbolo.getNombre() + "[...]" : simbolo.getNombre();

    }

    //Se puede guardar un valor 'actual' en algo de tipo 'esperado'? (un int se puede guardar en un float)
    private static boolean compatibles(TipoDato esperado, TipoDato actual) {
        return (esperado == actual && esperado != TipoDato.ARREGLO && esperado != TipoDato.VOID)
                || (esperado == TipoDato.FLOTANTE && actual == TipoDato.ENTERO);
    }

    private static boolean tiposNumericos(TipoDato izquierdo, TipoDato derecho) {
        return (izquierdo == TipoDato.ENTERO || izquierdo == TipoDato.FLOTANTE)
                && (derecho == TipoDato.ENTERO || derecho == TipoDato.FLOTANTE);
    }

    private static boolean esNombreValido(String nombre) {
        return nombre != null && nombre.matches("[a-zA-Z][a-zA-Z0-9]*");
    }

    private static boolean esCero(Object valor) {
        return valor instanceof Number && ((Number) valor).doubleValue() == 0;
    }

    private static Object convertir(TipoDato tipo, Object valor) {

        if (tipo == TipoDato.FLOTANTE && valor instanceof Number) {
            return ((Number) valor).doubleValue();
        }

        return valor;

    }

    //Calcula en compilacion el resultado de una operacion entre dos constantes
    private static Object calcular(Object izquierdo, Object derecho, String operador, TipoDato tipo) {

        if (izquierdo instanceof Boolean && derecho instanceof Boolean) {

            boolean a = (Boolean) izquierdo;
            boolean b = (Boolean) derecho;

            switch (operador) {
                case "and": return a && b;
                case "or": return a || b;
                case "==": return a == b;
                default: return a != b;
            }

        }

        if (izquierdo instanceof String && derecho instanceof String) {
            boolean iguales = izquierdo.equals(derecho);
            return "==".equals(operador) ? iguales : !iguales;
        }

        boolean flotante = izquierdo instanceof Double || derecho instanceof Double;

        if (flotante) {

            double a = ((Number) izquierdo).doubleValue();
            double b = ((Number) derecho).doubleValue();

            switch (operador) {
                case "+": return a + b;
                case "-": return a - b;
                case "*": return a * b;
                case "/": return a / b;
                case "%": return a % b;
                case "==": return a == b;
                case "!=": return a != b;
                case "<": return a < b;
                case ">": return a > b;
                case "<=": return a <= b;
                default: return a >= b;
            }

        }

        long a = ((Number) izquierdo).longValue();
        long b = ((Number) derecho).longValue();

        //Los int son de 16 bits en el 8086: el resultado se ajusta igual que en ejecucion
        switch (operador) {
            case "+": return GeneradorCodigo.int16(a + b);
            case "-": return GeneradorCodigo.int16(a - b);
            case "*": return GeneradorCodigo.int16(a * b);
            case "/": return GeneradorCodigo.int16(a / b);
            case "%": return GeneradorCodigo.int16(a % b);
            case "==": return a == b;
            case "!=": return a != b;
            case "<": return a < b;
            case ">": return a > b;
            case "<=": return a <= b;
            default: return a >= b;
        }

    }

    private static String formatoValor(Object valor) {
        return valor instanceof String ? "\"" + valor + "\"" : String.valueOf(valor);
    }

    private static String articulo(String categoria) {

        switch (categoria) {
            case "variable": return "una variable";
            case "constante": return "una constante";
            case "arreglo": return "un arreglo";
            case "parametro": return "un parametro";
            default: return categoria;
        }

    }

    private static String repetir(char caracter, int cantidad) {

        StringBuilder texto = new StringBuilder();

        for (int i = 0; i < cantidad; i++) {
            texto.append(caracter);
        }

        return texto.toString();

    }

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
