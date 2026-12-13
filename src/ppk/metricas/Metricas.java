package ppk.metricas;

import java.util.List;

/**
 * Métricas de una corrida de cualquiera de los 8 algoritmos.
 *
 * Recibe el resultado de la simulación (fin, llegada, ráfaga y Gantt) y calcula:
 * espera, turnaround (fin - llegada), throughput y % de CPU ociosa.
 *
 * Nota: Promedios calcula el retorno como fin, que es la forma del profesor.
 * Esta clase usa turnaround = fin - llegada, que es la definición de la rúbrica.
 * Con llegadas en 0 las dos dan lo mismo.
 *
 * Los procesos rechazados por la matriz de acceso (PPK.getDenegados()) no terminaron
 * su trabajo, así que se excluyen de promedios, máximos y throughput.
 *
 * El tiempo que un proceso pasa bloqueado por E/S no es espera en la cola de listos,
 * así que se resta de la espera si se pasa el arreglo tiempoES.
 */
public final class Metricas {

    private final int n;
    private final int[] fin, llegada, rafaga;
    private final List<int[]> gantt;   // cada tramo es {proceso, inicio, fin}; proceso = -1 es CPU ociosa
    private final boolean[] excluido;  // true = denegado por la matriz, no cuenta en las métricas
    private final int[] tiempoES;      // ticks que pasó bloqueado por E/S (0 si no hizo E/S)
    private final int contados;        // procesos que sí cuentan

    /** Para los 7 algoritmos clásicos: cuentan todos los procesos y nadie hace E/S. */
    public Metricas(int[] fin, int[] llegada, int[] rafaga, List<int[]> gantt) {
        this(fin, llegada, rafaga, gantt, null, null);
    }

    /** Para PPK sin E/S: pasar ppk.getDenegados() para excluirlos de las métricas. */
    public Metricas(int[] fin, int[] llegada, int[] rafaga, List<int[]> gantt, boolean[] denegados) {
        this(fin, llegada, rafaga, gantt, denegados, null);
    }

    /**
     * Para PPK completo: denegados = ppk.getDenegados(); tiempoES = ticks que cada proceso
     * pasó bloqueado (null si nadie hizo E/S).
     */
    public Metricas(int[] fin, int[] llegada, int[] rafaga, List<int[]> gantt,
                    boolean[] denegados, int[] tiempoES) {
        if (fin == null || llegada == null || rafaga == null || gantt == null)
            throw new IllegalArgumentException("Ningún dato puede ser null");
        if (fin.length != llegada.length || fin.length != rafaga.length)
            throw new IllegalArgumentException("fin, llegada y rafaga deben tener el mismo tamaño");
        this.n = fin.length;
        // Copias: si el planificador sigue modificando sus arreglos, las métricas no cambian
        this.fin = fin.clone();
        this.llegada = llegada.clone();
        this.rafaga = rafaga.clone();
        this.gantt = List.copyOf(gantt);
        if (denegados != null && denegados.length != n)
            throw new IllegalArgumentException("denegados debe tener un valor por proceso");
        if (tiempoES != null && tiempoES.length != n)
            throw new IllegalArgumentException("tiempoES debe tener un valor por proceso");
        this.excluido = denegados == null ? new boolean[n] : denegados.clone();
        this.tiempoES = tiempoES == null ? new int[n] : tiempoES.clone();
        int c = 0;
        for (int i = 0; i < n; i++) if (!excluido[i]) c++;
        this.contados = c;
    }

    /** true si el proceso fue denegado y no cuenta en las métricas. */
    public boolean esExcluido(int i) { return excluido[i]; }

    /** Cuántos procesos cuentan (todos menos los denegados). */
    public int procesosContados() { return contados; }

    // ---------- Por proceso ----------

    /** Tiempo en la cola de listos: fin - llegada - ráfaga - tiempo bloqueado por E/S. */
    public int espera(int i) { return fin[i] - llegada[i] - rafaga[i] - tiempoES[i]; }

    /** Tiempo desde que llega hasta que termina: fin - llegada. */
    public int turnaround(int i) { return fin[i] - llegada[i]; }

    // ---------- Promedios y máximos ----------

    public double esperaPromedio() {
        if (contados == 0) return 0;
        int suma = 0;
        for (int i = 0; i < n; i++) if (!excluido[i]) suma += espera(i);
        return (double) suma / contados;
    }

    public double turnaroundPromedio() {
        if (contados == 0) return 0;
        int suma = 0;
        for (int i = 0; i < n; i++) if (!excluido[i]) suma += turnaround(i);
        return (double) suma / contados;
    }

    /** La espera más larga de un proceso: es el argumento de PPK (espera acotada). */
    public int esperaMaxima() {
        int max = 0;
        for (int i = 0; i < n; i++) if (!excluido[i]) max = Math.max(max, espera(i));
        return max;
    }

    /** Proceso con la espera más larga (0 = A, 1 = B, ...); -1 si ninguno cuenta. */
    public int procesoConMayorEspera() {
        int peor = -1;
        for (int i = 0; i < n; i++)
            if (!excluido[i] && (peor == -1 || espera(i) > espera(peor))) peor = i;
        return peor;
    }

    // ---------- CPU ----------

    /**
     * Tick en que termina el último proceso (la simulación empieza en 0).
     * Los tramos ociosos que quedan después del último proceso no cuentan:
     * la simulación ya terminó.
     */
    public int tiempoTotal() {
        int total = 0;
        for (int[] tramo : gantt) if (tramo[0] != -1) total = Math.max(total, tramo[2]);
        return total;
    }

    /** Suma de los tramos marcados con -1 en el Gantt, hasta el fin del último proceso. */
    public int tiempoOcioso() {
        int total = tiempoTotal(), ocioso = 0;
        for (int[] tramo : gantt) {
            if (tramo[0] != -1) continue;
            int inicio = Math.min(tramo[1], total), fin = Math.min(tramo[2], total);
            ocioso += Math.max(0, fin - inicio);
        }
        return ocioso;
    }

    /** Procesos terminados por tick (sin contar a los denegados). */
    public double throughput() {
        int total = tiempoTotal();
        return total == 0 ? 0 : (double) contados / total;
    }

    public double porcentajeCpuOciosa() {
        int total = tiempoTotal();
        return total == 0 ? 0 : 100.0 * tiempoOcioso() / total;
    }

    // ---------- Para mostrar en Comparar o en la ventana de PPK ----------

    public String resumen() {
        int peor = procesoConMayorEspera();
        String texto = String.format(
                "Espera promedio: %.2f | Turnaround promedio: %.2f | Espera máxima: %d (%s)%n"
              + "Throughput: %.3f procesos/tick | CPU ociosa: %.1f %% (%d de %d ticks)",
                esperaPromedio(), turnaroundPromedio(), esperaMaxima(),
                peor == -1 ? "-" : String.valueOf((char) ('A' + peor)),
                throughput(), porcentajeCpuOciosa(), tiempoOcioso(), tiempoTotal());
        if (contados < n) texto += String.format("%nExcluidos por acceso denegado: %d", n - contados);
        return texto;
    }
}
