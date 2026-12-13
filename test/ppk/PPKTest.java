package ppk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ppk.modelo.mano;
import ppk.modelo.mazo;
import ppk.planificador.PPK;

/** Pruebas del algoritmo PPK (pruebas 1 a 4). */
class PPKTest {

    /** Mazo que reparte siempre la misma lista de cartas, para el caso manual. */
    static class MazoFijo extends mazo {
        private final int[] cartas;
        private int siguiente = 0;

        MazoFijo(int... cartas) {
            super(0, 1, 1);
            this.cartas = cartas;
        }

        @Override
        public int sacar() {
            return cartas[siguiente++ % cartas.length];
        }
    }

    // Caso manual de la Parte 1: 5 procesos que llegan en 0, mesa de 3, K = 3
    private static final int[] RAFAGA = {8, 3, 5, 2, 6};
    private static final int[] LLEGADA = {0, 0, 0, 0, 0};

    private static PPK casoManual() {
        return new PPK(5, RAFAGA, LLEGADA, 3, 3, new MazoFijo(4, 6, 2, 3, 5, 4, 2));
    }

    @Test


    @DisplayName("1. El ranking ordena Escalera real > Full > Par")
    void rankingDeManos() {
        // clase: 0 = Escalera real (f = c), 1 = Full (f < c), 2 = Par (f > c)
        assertEquals(0, mano.clase(5, 5));
        assertEquals(1, mano.clase(3, 5));
        assertEquals(2, mano.clase(7, 5));

        int[] fichas = {5, 3, 7};      // A: Escalera real, B: Full, C: Par contra la carta 5
        int[] perdidas = {0, 0, 0};
        assertTrue(mano.esMejor(0, 1, fichas, perdidas, 5), "Escalera real le gana a Full");
        assertTrue(mano.esMejor(1, 2, fichas, perdidas, 5), "Full le gana a Par");
        assertFalse(mano.esMejor(2, 0, fichas, perdidas, 5), "Par no le gana a Escalera real");
    }

    @Test
    @DisplayName("2. Un jugador con m = K gana la siguiente mano por all-in")
    void allInConMIgualK() {
        PPK ppk = casoManual();
        ppk.ejecutar();
        List<String> bitacora = ppk.getBitacora();
        // En la mano 4, A lleva 3 manos perdidas (= K) y gana aunque E tiene mejor ajuste
        assertTrue(bitacora.get(3).startsWith("Mano 4: carta 3, gana A (ALL-IN)"),
                "Se esperaba que A ganara la mano 4 por all-in, pero fue: " + bitacora.get(3));
    }

    @Test
    @DisplayName("3. El caso manual da espera promedio 7.8 y retorno 12.6")
    void casoManual78() {
        PPK ppk = casoManual();
        ppk.ejecutar();
        int[] fin = ppk.getFin();
        double espera = 0, retorno = 0;
        for (int i = 0; i < 5; i++) {
            espera += fin[i] - LLEGADA[i] - RAFAGA[i];
            retorno += fin[i] - LLEGADA[i];
        }
        assertEquals(7.8, espera / 5, 0.001);
        assertEquals(12.6, retorno / 5, 0.001);
    }

    @Test
    @DisplayName("4. La mesa nunca tiene más de M jugadores")
    void mesaNuncaPasaDeM() {
        int n = 10, sillas = 3;
        int[] rafaga = new int[n], llegada = new int[n];
        for (int i = 0; i < n; i++) {
            rafaga[i] = 2 + i % 5;
            llegada[i] = i;
        }
        PPK ppk = new PPK(n, rafaga, llegada, sillas, 3, new mazo(42, 2, 8));
        int manos = 0;
        while (ppk.jugarMano()) {
            assertTrue(ppk.getMesa().size() <= sillas, "La mesa tiene " + ppk.getMesa().size() + " jugadores");
            manos++;
        }
        assertTrue(ppk.termino(), "Deben terminar todos los procesos");
        assertTrue(manos > 0);
    }
}
