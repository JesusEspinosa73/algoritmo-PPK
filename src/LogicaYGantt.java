import java.util.ArrayList;
import java.util.List;
import ppk.planificador.PPK;
public class LogicaYGantt {

    private int n, quantum;
    private int[] rafaga, llegada, prioridad, fin;
    private List<int[]> gantt;
    private List<Integer> orden, cola;
    private int tiempo, siguiente;
    private List<String> bitacora = new ArrayList<>();

    public LogicaYGantt(int n, int quantum, int[] rafaga, int[] llegada, int[] prioridad) {
        this.n = n;
        this.quantum = quantum;
        this.rafaga = rafaga;
        this.llegada = llegada;
        this.prioridad = prioridad;
    }

    // Simula la ejecución de cualquier algoritmo y arma el diagrama de Gantt
    public void ejecutar(int alg) {
        if (alg == 7) {                       // PPK (Póker)
            PPK ppk = new PPK(n, rafaga, llegada);
            ppk.ejecutar();
            gantt = ppk.getGantt();
            fin = ppk.getFin();
            bitacora = ppk.getBitacora();
            return;
        }
        int[] restante = rafaga.clone();
        fin = new int[n];
        gantt = new ArrayList<>();
        orden = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            orden.add(i);
        }
        orden.sort((a, b) -> llegada[a] - llegada[b]);

        cola = new ArrayList<>();
        tiempo = 0;
        siguiente = 0;
        meterLlegados();

        int terminados = 0;
        while (terminados < n) {

            // Si no hay procesos listos, la CPU descansa (-)
            if (cola.isEmpty()) {
                int llega = llegada[orden.get(siguiente)];
                gantt.add(new int[]{-1, tiempo, llega});
                tiempo = llega;
                meterLlegados();
            }

            // Elige el siguiente proceso según el algoritmo
            int p = Algoritmos.elegir(alg, cola, rafaga, prioridad);
            cola.remove(Integer.valueOf(p));

            // Define cuánto tiempo corre (completo o limitado por el Quantum)
            int dura = Math.min(restante[p], (alg >= 5 ? quantum : restante[p]));

            gantt.add(new int[]{p, tiempo, tiempo + dura});
            tiempo += dura;
            restante[p] -= dura;

            meterLlegados();

            // Si le falta terminar, vuelve a la cola; si no, finaliza
            if (restante[p] > 0) {
                cola.add(p);
            } else {
                fin[p] = tiempo;
                terminados++;
            }
        }
    }


    // Pasa los procesos a la cola conforme van llegando en el tiempo
    private void meterLlegados()
    {
        while (siguiente < n && llegada[orden.get(siguiente)] <= tiempo)
        {
            cola.add(orden.get(siguiente));
            siguiente++;
        }
    }
    public int[] getFin() {
        return fin;
    }
    public List<int[]> getGantt() {
        return gantt;
    }
    public List<String> getBitacora() {return bitacora;}
}
