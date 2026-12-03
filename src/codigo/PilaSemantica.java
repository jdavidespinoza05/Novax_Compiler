package codigo;

import java.util.ArrayDeque;
import java.util.Deque;

public class PilaSemantica {
    
    //La lista que servira de pila para los RS, se usa Deque para evitar problemas de limite/posiciones
    private final Deque<RegistroSemantico> registros = new ArrayDeque<>();

    //Funcion que hace push a los registros semanticos
    public void hacerPush(RegistroSemantico registro) {
        registros.push(registro);
    }

    //Funcion que hace pop a los registros semanticos
    public RegistroSemantico hacerPop() {
        return registros.pop();
    }

    //Funcion que localiza el tope de la pila semantica
    public RegistroSemantico topePila() {
        return registros.peek();  //No elimina el tope
    }

}