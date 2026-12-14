package ppk.planificador;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import ppk.modelo.mazo;
import ppk.modelo.mano;
import ppk.modelo.proceso.Estado;

// Planificacion por Poker (PPK)
// - Los procesos esperan en la SALA y compiten sentados en la MESA (maximo 'sillas').
// - En cada mano el crupier saca una carta = quantum.
// - Gana el proceso cuyas fichas (tiempo que le falta) mejor encajan en la carta.
// - Anti-inanicion: quien pierde K manos seguidas gana la siguiente (all-in).
public class PPK {

    private final int sillas, k;
    private final mazo mazo;

    private final int n;
    private final int[] llegada, fichas, perdidas, fin;
    private final Estado[] estado;
    private final List<int[]> gantt = new ArrayList<>();
    private final List<String> bitacora = new ArrayList<>();

    // Estado de la partida (atributos para poder jugar mano por mano)
    private final List<Integer> sala = new ArrayList<>();   // esperan silla (FIFO)
    private final List<Integer> mesa = new ArrayList<>();   // compiten en esta mano
    private int tiempo = 0, terminados = 0, numMano = 0;
    private int cartaActual = 0;     // ultima carta repartida
    private int enEjecucion = -1;    // ultimo proceso que gano (-1 = CPU ociosa)

    // Hebras: cada proceso tiene 1 o mas hebras que se turnan los ticks de su carta
    private final int[] hebras;      // cuantas hebras tiene cada proceso
    private final int[] turnoHebra;  // a que hebra le toca el siguiente tick
    private int hebraActual = -1;    // ultima hebra que corrio

    // E/S: un proceso marcado pide E/S al terminar su siguiente turno
    private final int[] pideES;      // duracion de la E/S pendiente (0 = no pide)
    private final int[] finES;       // tick en que termina su E/S (-1 = no esta bloqueado)

    // Seguridad: pregunta si el proceso p tiene permiso de usar el CPU.
    // Por defecto todos pueden; el Kernel lo cambia para consultar la matriz de acceso.
    private IntPredicate tienePermiso = p -> true;
    private final boolean[] denegado;   // procesos sacados por no tener permiso

    // Valores de ppk.properties (si falta algo: 5 sillas, K = 3, cartas de 2 a 8, semilla 42)
    public PPK(int n, int[] rafaga, int[] llegada) {
        this(n, rafaga, llegada, config("sillas", 5), config("k", 3),
                new mazo(config("semilla", 42), config("cartaMin", 2), config("cartaMax", 8)));
    }

    // Parametros de ppk.properties: primero junto al .jar, si no, el que va dentro del proyecto
    private static final Properties CONFIG = cargarConfig();

    private static Properties cargarConfig() {
        Properties p = new Properties();
        try (InputStream in = new FileInputStream("ppk.properties")) {
            p.load(in);
        } catch (IOException e) {
            try (InputStream in = PPK.class.getResourceAsStream("/ppk.properties")) {
                if (in != null) p.load(in);
            } catch (IOException ignorada) { }
        }
        return p;
    }

    // Lee un parametro; si no esta o esta mal escrito usa el valor por defecto
    public static int config(String clave, int porDefecto) {
        try {
            return Integer.parseInt(CONFIG.getProperty(clave, "" + porDefecto).trim());
        } catch (NumberFormatException e) {
            return porDefecto;
        }
    }

    public PPK(int n, int[] rafaga, int[] llegada, int sillas, int k, mazo mazo) {
        this.n = n;
        this.llegada = llegada;
        this.fichas = rafaga.clone();
        this.perdidas = new int[n];
        this.fin = new int[n];
        this.estado = new Estado[n];
        for (int i = 0; i < n; i++) estado[i] = Estado.NUEVO;
        this.hebras = new int[n];
        this.turnoHebra = new int[n];
        for (int i = 0; i < n; i++) hebras[i] = 1;   // por defecto, 1 hebra
        this.pideES = new int[n];
        this.finES = new int[n];
        for (int i = 0; i < n; i++) finES[i] = -1;
        this.denegado = new boolean[n];
        this.sillas = sillas;
        this.k = k;
        this.mazo = mazo;
    }

    // Cambia cuantas hebras tiene un proceso (antes de empezar a jugar)
    public synchronized void setHebras(int p, int cantidad) {
        if (cantidad < 1) throw new IllegalArgumentException("Un proceso necesita al menos 1 hebra");
        hebras[p] = cantidad;
    }

    // Marca que el proceso p pedira E/S al terminar su siguiente turno (boton "Simular E/S")
    public synchronized void bloquear(int p, int duracion) {
        if (duracion < 1) throw new IllegalArgumentException("La E/S debe durar al menos 1 tick");
        if (estado[p] == Estado.TERMINADO) return;   // ya no necesita E/S
        pideES[p] = duracion;
    }

    // El Kernel define como se revisan los permisos (por ejemplo, con la matriz de acceso)
    public synchronized void setVerificador(IntPredicate verificador) {
        this.tienePermiso = verificador;
    }

    // Corre la simulacion completa (la usa la ventana de algoritmos y Comparar)
    public synchronized void ejecutar() {
        while (jugarMano()) { }
    }

    // Juega UNA sola mano. Devuelve false cuando ya terminaron todos los procesos.
    public synchronized boolean jugarMano() {
        if (terminados == n) return false;

        // 1. Los que ya llegaron o terminaron su E/S pasan a la sala (-> Listo)
        liberarBloqueados();
        admitir(sala, tiempo);

        // 2. Se sientan en la mesa mientras haya sillas libres
        // Revision 1 de permisos: sin permiso no ocupa silla
        while (mesa.size() < sillas && !sala.isEmpty()) {
            int p = sala.remove(0);
            if (!tienePermiso.test(p)) {
                denegar(p);
                continue;
            }
            perdidas[p] = 0;
            mesa.add(p);
        }
        if (terminados == n) return false;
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

        // Revision 2 de permisos: justo antes de ejecutar (por si se lo quitaron mientras esperaba).
        // Si ya no tiene permiso, sale del juego y gana el siguiente del ranking en esta misma mano.
        while (!tienePermiso.test(g)) {
            mesa.remove(Integer.valueOf(g));
            denegar(g);
            if (mesa.isEmpty()) return true;   // nadie mas en la mesa: se juega otra mano
            g = elegirGanador(mesa, c);
        }

        boolean allIn = perdidas[g] >= k;
        String jugada = allIn ? "ALL-IN" : mano.NOMBRES[mano.clase(fichas[g], c)];

        // 5. El ganador corre hasta 'c' ticks (Listo -> Ejecucion)
        estado[g] = Estado.EJECUCION;
        enEjecucion = g;
        int usados = Math.min(c, fichas[g]);
        String quienes = turnarHebras(g, usados);
        gantt.add(new int[]{g, tiempo, tiempo + usados});
        tiempo += usados;
        fichas[g] -= usados;
        numMano++;

        // 6. El ganador se levanta y los demas suman una mano perdida
        mesa.remove(Integer.valueOf(g));
        for (int p : mesa) perdidas[p]++;
        liberarBloqueados();     // los que terminaron su E/S mientras corria
        admitir(sala, tiempo);   // y los que llegaron mientras corria van antes que el

        String resultado;
        if (fichas[g] == 0) {
            estado[g] = Estado.TERMINADO;      // Ejecucion -> Terminado
            fin[g] = tiempo;
            terminados++;
            pideES[g] = 0;
            resultado = ", termina";
        } else if (pideES[g] > 0) {
            estado[g] = Estado.BLOQUEADO;      // Ejecucion -> Bloqueado (pidio E/S)
            finES[g] = tiempo + pideES[g];
            pideES[g] = 0;
            resultado = ", le faltan " + fichas[g] + ", pide E/S hasta t=" + finES[g];
        } else {
            estado[g] = Estado.LISTO;          // Ejecucion -> Listo
            sala.add(g);                       // vuelve al final de la sala
            resultado = ", le faltan " + fichas[g];
        }

        bitacora.add("Mano " + numMano + ": carta " + c + ", gana " + nombre(g)
                + " (" + jugada + "), corre de " + (tiempo - usados) + " a " + tiempo
                + (hebras[g] > 1 ? " con hebras " + quienes : "")
                + resultado);
        return true;
    }

    // Anti-inanicion primero; si nadie llego a K manos perdidas, gana la mejor mano
    private int elegirGanador(List<Integer> mesa, int c) {
        int forzado = -1;
        for (int p : mesa) {
            if (perdidas[p] >= k && (forzado == -1 || perdidas[p] > perdidas[forzado])) forzado = p;
        }
        if (forzado != -1) return forzado;

        int mejor = mesa.get(0);
        for (int p : mesa) {
            if (mano.esMejor(p, mejor, fichas, perdidas, c)) mejor = p;
        }
        return mejor;
    }

    // Las hebras del proceso g se turnan 1 tick cada una. Regresa el orden, por ejemplo "1,2,3,1"
    private String turnarHebras(int g, int ticks) {
        StringBuilder orden = new StringBuilder();
        for (int t = 0; t < ticks; t++) {
            hebraActual = turnoHebra[g];
            if (orden.length() > 0) orden.append(",");
            orden.append(hebraActual + 1);
            turnoHebra[g] = (turnoHebra[g] + 1) % hebras[g];
        }
        return orden.toString();
    }

    // Nuevo -> Listo, en orden de llegada
    private void admitir(List<Integer> sala, int tiempo) {
        List<Integer> nuevos = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (estado[i] == Estado.NUEVO && llegada[i] <= tiempo) nuevos.add(i);
        }
        nuevos.sort((a, b) -> llegada[a] - llegada[b]);
        for (int p : nuevos) {
            estado[p] = Estado.LISTO;
            sala.add(p);
        }
    }

    // Siguiente momento en que alguien estara listo: una llegada o el fin de una E/S
    private int siguienteLlegada() {
        int min = Integer.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            if (estado[i] == Estado.NUEVO) min = Math.min(min, llegada[i]);
            if (estado[i] == Estado.BLOQUEADO) min = Math.min(min, finES[i]);
        }
        return min;
    }

    // Un proceso sin permiso pasa a Terminado con el motivo "acceso denegado"
    private void denegar(int p) {
        estado[p] = Estado.TERMINADO;
        denegado[p] = true;
        fin[p] = tiempo;
        terminados++;
        bitacora.add(nombre(p) + ": acceso denegado, pasa a Terminado en t=" + tiempo);
    }

    // Bloqueado -> Listo: los que ya terminaron su E/S vuelven al final de la sala
    private void liberarBloqueados() {
        for (int i = 0; i < n; i++) {
            if (estado[i] == Estado.BLOQUEADO && finES[i] <= tiempo) {
                estado[i] = Estado.LISTO;
                finES[i] = -1;
                sala.add(i);
            }
        }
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
    public synchronized int[] getHebras() { return hebras.clone(); }
    public synchronized int getHebraActual() { return hebraActual; }
    public synchronized int[] getFinES() { return finES.clone(); }
    public synchronized boolean[] getDenegados() { return denegado.clone(); }
}