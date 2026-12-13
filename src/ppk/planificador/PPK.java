package ppk.planificador;



    import ppk.modelo.mazo;

    import ppk.modelo.mano;
    import ppk.modelo.proceso.Estado;

    import java.util.ArrayList;
    import java.util.List;

// (PPK)
// - Los procesos esperan en la SALA y compiten sentados en la MESA (máximo 'sillas').
// - En cada mano el crupier saca una carta = quantum.
// - Gana el proceso cuyas fichas (tiempo que le falta) mejor encajan en la carta.
// - Anti-inanición: quien pierde K manos seguidas gana la siguiente (all-in).
public class PPK {

    private final int sillas, k, n;
    private final mazo mazo;

    private final int[] llegada, fichas, perdidas, fin;

    private final Estado[] estado;

    private final List<int[]> gantt = new ArrayList<>();

    private final List<String> bitacora = new ArrayList<>();

    // Estado de la partida (atributos para poder jugar mano por mano)
    // esperan silla
    private final List<Integer> sala = new ArrayList<>();
    private final List<Integer> mesa = new ArrayList<>();
    private int tiempo = 0, terminados = 0, numMano = 0;
    private int cartaActual = 0;
    private int enEjecucion = -1;

    // Valores por defecto: 5 sillas, K = 5, cartas de 2 a 8, semilla 42
    public PPK(int n, int[] rafaga, int[] llegada) {
        this(n, rafaga, llegada, 5, 5, new mazo(42, 2, 8));
    }

    public PPK(int n, int[] rafaga, int[] llegada, int sillas, int k, mazo mazo) {
        this.n = n;
        this.llegada = llegada;
        this.fichas = rafaga.clone();
        this.perdidas = new int[n];
        this.fin = new int[n];
        this.estado = new Estado[n];
        for (int i = 0; i < n; i++) estado[i] = Estado.NUEVO;
        this.sillas = sillas;
        this.k = k;
        this.mazo = mazo;
    }

    // Corre la simulacion completa (la usa la ventana de algoritmos y Comparar)
    public synchronized void ejecutar() {
        while (jugarMano()) { }
    }

    // Juega UNA sola mano. Devuelve false cuando ya terminaron todos los procesos.
    public synchronized boolean jugarMano() {
        if (terminados == n) return false;

        // 1. Los que ya llegaron pasan a la sala (Nuevo -> Listo)
        admitir(sala, tiempo);

        // 2. Se sientan en la mesa mientras haya sillas libres
        while (mesa.size() < sillas && !sala.isEmpty()) {
            int p = sala.remove(0);
            perdidas[p] = 0;
            mesa.add(p);
        }

        // 3. Si no hay nadie, el CPU descansa hasta la siguiente llegada
        if (mesa.isEmpty()) {
            int siguiente = siguienteLlegada();
            gantt.add(new int[]{-1, tiempo, siguiente});
            tiempo = siguiente;
            enEjecucion = -1;
            return true;
        }

        // 4. El crupier saca una carta y se elige al ganador
        int c = mazo.sacar();
        cartaActual = c;
        int g = elegirGanador(mesa, c);
        boolean allIn = perdidas[g] >= k;
        String jugada = allIn ? "ALL-IN" : mano.NOMBRES[mano.clase(fichas[g], c)];

        // 5. El ganador corre hasta 'c' ticks (Listo -> Ejecucion)
        estado[g] = Estado.EJECUCION;
        enEjecucion = g;
        int usados = Math.min(c, fichas[g]);
        gantt.add(new int[]{g, tiempo, tiempo + usados});
        tiempo += usados;
        fichas[g] -= usados;
        numMano++;

        // 6. El ganador se levanta y los demas suman una mano perdida
        mesa.remove(Integer.valueOf(g));
        for (int p : mesa) perdidas[p]++;
        admitir(sala, tiempo);   // los que llegaron mientras corria van antes que el

        if (fichas[g] == 0) {
            estado[g] = Estado.TERMINADO;
            fin[g] = tiempo;
            terminados++;
        } else {
            estado[g] = Estado.LISTO;
            sala.add(g);         // vuelve al final de la sala
        }

        bitacora.add("Mano " + numMano + ": carta " + c + ", gana " + nombre(g)
                + " (" + jugada + "), corre de " + (tiempo - usados) + " a " + tiempo
                + (fichas[g] == 0 ? ", termina" : ", le faltan " + fichas[g]));
        return true;
    }


    // Anti-inanición primero; si nadie llegó a K manos perdidas, gana la mejor mano
    private int elegirGanador(List<Integer> mesa, int c)
    {
        int forzado = -1;
        for (int p : mesa)
        {
            if (perdidas[p] >= k && (forzado == -1 || perdidas[p] > perdidas[forzado])) forzado = p;
        }
        if (forzado != -1) return forzado;

        int mejor = mesa.get(0);

        for (int p : mesa)
        {
            if (mano.esMejor(p, mejor, fichas, perdidas, c)) mejor = p;
        }
        return mejor;
    }

    // Nuevo -> Listo, en orden de llegada
    private void admitir(List<Integer> sala, int tiempo)
    {
        List<Integer> nuevos = new ArrayList<>();
        for (int i = 0; i < n; i++)
        {
            if (estado[i] == Estado.NUEVO && llegada[i] <= tiempo) nuevos.add(i);
        }
        nuevos.sort((a, b) -> llegada[a] - llegada[b]);
        for (int p : nuevos)
        {
            estado[p] = Estado.LISTO;
            sala.add(p);
        }
    }

    // Tiempo de llegada más próximo entre los que aún no llegan
    private int siguienteLlegada() {
        int min = Integer.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            if (estado[i] == Estado.NUEVO) min = Math.min(min, llegada[i]);
        }
        return min;
    }


    private String nombre(int p) { return String.valueOf((char) ('A' + p)); }

    // Getters: regresan COPIAS para que la ventana nunca vea una mano a medio jugar
    public synchronized List<int[]> getGantt() { return new ArrayList<>(gantt); }
    public synchronized int[] getFin() { return fin.clone(); }
    public synchronized List<String> getBitacora() { return new ArrayList<>(bitacora); }
    public synchronized List<Integer> getMesa() { return new ArrayList<>(mesa); }
    public synchronized List<Integer> getSala() { return new ArrayList<>(sala); }
    public synchronized int[] getFichas() { return fichas.clone(); }
    public synchronized int[] getPerdidas() { return perdidas.clone(); }
    public synchronized Estado[] getEstados() { return estado.clone(); }
    public synchronized int getCartaActual() { return cartaActual; }
    public synchronized int getEnEjecucion() { return enEjecucion; }
    public synchronized int getTiempo() { return tiempo; }
    public synchronized boolean termino() { return terminados == n; }


}
