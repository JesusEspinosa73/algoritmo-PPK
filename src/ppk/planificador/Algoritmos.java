package ppk.planificador;

import java.util.List;

public class Algoritmos {
    public static int elegir(int alg, List<Integer> cola, int[] rafaga, int[] prioridad) {
        if (alg == 1) return cola.get(cola.size() - 1); // LIFO
        int mejor = cola.get(0); // FIFO y RR
        for (int p : cola) {
            if (alg == 2 && rafaga[p] < rafaga[mejor]) mejor = p;
            if ((alg == 3 || alg == 6) && prioridad[p] < prioridad[mejor]) mejor = p;
            if (alg == 4 && (rafaga[p] < rafaga[mejor] || (rafaga[p] == rafaga[mejor] && prioridad[p] < prioridad[mejor]))) mejor = p;
        }
        return mejor;
    }
}