package ppk.kernel;

import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

import ppk.planificador.PPK;
import ppk.seguridad.MatrizAcceso;
import ppk.seguridad.MatrizAcceso.Derecho;
import ppk.seguridad.MatrizAcceso.Dominio;
import ppk.seguridad.MatrizAcceso.Objeto;

/**
 * Kernel simulado. Es la única puerta para jugar una mano de PPK.
 *
 * NOMBRE
 *     sysPlanifica - juega una mano de PPK y asigna el CPU al ganador
 *
 * SINOPSIS
 *     int kernel.sysPlanifica(int pidLlamador)
 *
 * DESCRIPCIÓN
 *     Cambia a modo kernel y verifica que el llamador tenga el derecho PLANIFICAR
 *     sobre el CPU. Juega una mano de PPK; dentro de la mano, PPK revisa el derecho
 *     EJECUTAR de cada proceso antes de sentarlo y antes de ejecutarlo (verificador
 *     conectado en el constructor). Manda las líneas nuevas de la bitácora al log
 *     y regresa a modo usuario.
 *
 *     pidLlamador = PID_SISTEMA (-1) es el reloj del sistema, con dominio KERNEL.
 *     pidLlamador = 0..n-1 es un proceso (0 = A, 1 = B, ...) con su propio dominio.
 *
 * VALOR DE RETORNO
 *     >= 0    número del proceso que ganó la mano y se ejecutó
 *       -4    OCIOSO: la mano no ejecutó a nadie (CPU ociosa o todos denegados)
 *       -5    FIN: ya terminaron todos los procesos
 *
 * ERRORES
 *     -1 EPERM    el llamador no tiene el derecho PLANIFICAR
 *     -2 EBUSY    otra mano está en curso (tryLock falló)
 *     -3 EINVAL   pidLlamador no existe
 */
public final class Kernel {

    // Número de la llamada en la tabla de llamadas al sistema
    public static final int SYS_PLANIFICA = 1;

    // Llamador especial: el reloj del sistema
    public static final int PID_SISTEMA = -1;

    // Códigos de retorno
    public static final int EPERM = -1;
    public static final int EBUSY = -2;
    public static final int EINVAL = -3;
    public static final int OCIOSO = -4;
    public static final int FIN = -5;

    private final PPK ppk;
    private final MatrizAcceso matriz;
    private final Dominio[] dominio;                 // dominio de cada proceso; no cambia
    private final ReentrantLock candado = new ReentrantLock();
    private final Consumer<String> log;              // a dónde van las líneas de la bitácora

    private volatile boolean modoKernel = false;     // true solo mientras corre la llamada
    private int lineasRegistradas = 0;               // líneas de la bitácora ya mandadas al log

    /**
     * @param ppk     el planificador
     * @param matriz  la matriz de acceso (MatrizAcceso.porDefecto() para la tabla acordada)
     * @param dominio el dominio de cada proceso, uno por proceso
     * @param log     recibe cada línea nueva de la bitácora (el CifradorLog, o System.out::println)
     */
    public Kernel(PPK ppk, MatrizAcceso matriz, Dominio[] dominio, Consumer<String> log) {
        if (ppk == null || matriz == null || dominio == null)
            throw new IllegalArgumentException("ppk, matriz y dominio son obligatorios");
        this.ppk = ppk;
        this.matriz = matriz;
        this.dominio = dominio.clone();
        this.log = log == null ? linea -> { } : log;

        // Las dos revisiones de cada proceso (antes de sentarse y antes de ejecutar)
        // las hace PPK con este verificador, consultando la matriz en ese momento.
        final Dominio[] dom = this.dominio;
        ppk.setVerificador(p -> p >= 0 && p < dom.length
                && matriz.puede(dom[p], Objeto.CPU, Derecho.EJECUTAR));
    }

    /** Tabla de llamadas al sistema: por ahora solo existe SYS_PLANIFICA. */
    public int trap(int numeroLlamada, int pidLlamador) {
        if (numeroLlamada == SYS_PLANIFICA) return sysPlanifica(pidLlamador);
        return EINVAL;
    }

    /** Juega una mano de PPK. Ver la descripción de la clase. */
    public int sysPlanifica(int pidLlamador) {
        // EBUSY: si otro hilo ya está jugando una mano, no se espera
        if (!candado.tryLock()) {
            registrar("sysPlanifica(" + nombre(pidLlamador) + ") = EBUSY: otra mano está en curso");
            return EBUSY;
        }
        modoKernel = true;   // usuario -> kernel
        try {
            // EINVAL: el llamador debe ser el sistema o un proceso que exista
            if (pidLlamador != PID_SISTEMA && (pidLlamador < 0 || pidLlamador >= dominio.length)) {
                registrar("sysPlanifica(" + pidLlamador + ") = EINVAL: el proceso no existe");
                return EINVAL;
            }

            // EPERM: el llamador necesita PLANIFICAR sobre el CPU
            Dominio d = dominioDe(pidLlamador);
            if (!matriz.puede(d, Objeto.CPU, Derecho.PLANIFICAR)) {
                registrar("sysPlanifica(" + nombre(pidLlamador) + ") = EPERM: " + d
                        + " no tiene PLANIFICAR sobre CPU");
                return EPERM;
            }

            if (ppk.termino()) return FIN;

            // Se juega la mano. El ganador se sabe por el tramo que la mano agrega al Gantt.
            int tramosAntes = ppk.getGantt().size();
            boolean siguio = ppk.jugarMano();
            List<int[]> gantt = ppk.getGantt();
            mandarBitacoraAlLog();

            int resultado = OCIOSO;
            if (gantt.size() > tramosAntes) {
                int[] ultimo = gantt.get(gantt.size() - 1);
                if (ultimo[0] >= 0) resultado = ultimo[0];
            }
            if (!siguio && resultado == OCIOSO) return FIN;
            return resultado;
        } finally {
            modoKernel = false;  // kernel -> usuario
            candado.unlock();
        }
    }

    // ---------- Acciones de la ventana ----------

    /** Botón "Revocar permiso": le quita EJECUTAR sobre el CPU a todo un dominio. */
    public void revocarEjecutar(Dominio d) {
        matriz.revocar(d, Objeto.CPU, Derecho.EJECUTAR);
        registrar("Matriz: se revoca EJECUTAR sobre CPU al dominio " + d);
    }

    /** Devuelve el permiso quitado con revocarEjecutar. */
    public void otorgarEjecutar(Dominio d) {
        matriz.otorgar(d, Objeto.CPU, Derecho.EJECUTAR);
        registrar("Matriz: se otorga EJECUTAR sobre CPU al dominio " + d);
    }

    /** Botón "Simular E/S": el proceso p pide E/S al terminar su siguiente turno. */
    public void simularES(int p, int duracion) {
        ppk.bloquear(p, duracion);
        registrar(nombre(p) + " pedirá E/S de " + duracion + " ticks al terminar su siguiente turno");
    }

    // ---------- Consultas ----------

    public boolean isModoKernel() { return modoKernel; }
    public PPK getPPK() { return ppk; }
    public MatrizAcceso getMatriz() { return matriz; }
    public Dominio getDominio(int p) { return dominio[p]; }
    public int numeroDeProcesos() { return dominio.length; }

    /** Texto para mostrar un código de retorno en la ventana o en el log. */
    public static String describir(int codigo) {
        switch (codigo) {
            case EPERM:  return "EPERM";
            case EBUSY:  return "EBUSY";
            case EINVAL: return "EINVAL";
            case OCIOSO: return "OCIOSO";
            case FIN:    return "FIN";
            default:     return codigo >= 0 ? "gana " + (char) ('A' + codigo) : "desconocido";
        }
    }

    // ---------- Internos ----------

    private Dominio dominioDe(int pid) {
        return pid == PID_SISTEMA ? Dominio.KERNEL : dominio[pid];
    }

    private String nombre(int pid) {
        if (pid == PID_SISTEMA) return "SISTEMA";
        if (pid >= 0 && pid < 26) return String.valueOf((char) ('A' + pid));
        return String.valueOf(pid);
    }

    // Manda al log las líneas que PPK agregó a su bitácora desde la última llamada
    private void mandarBitacoraAlLog() {
        List<String> bitacora = ppk.getBitacora();
        for (int i = lineasRegistradas; i < bitacora.size(); i++) log.accept(bitacora.get(i));
        lineasRegistradas = bitacora.size();
    }

    private void registrar(String linea) {
        log.accept(linea);
    }
}
