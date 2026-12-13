package ppk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.crypto.AEADBadTagException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ppk.kernel.Kernel;
import ppk.modelo.mazo;
import ppk.planificador.PPK;
import ppk.seguridad.CifradorLog;
import ppk.seguridad.MatrizAcceso;
import ppk.seguridad.MatrizAcceso.Dominio;

/** Pruebas de sysPlanifica(), la matriz de acceso y el log cifrado (pruebas 5 a 7). */
class SeguridadTest {

    private static final Dominio U = Dominio.USUARIO;

    private static PPK ppkDePrueba() {
        int[] rafaga = {8, 3, 5, 2, 6};
        return new PPK(5, rafaga, new int[5], 3, 3, new mazo(42, 2, 8));
    }

    @Test
    @DisplayName("5. sysPlanifica() regresa EPERM si el llamador no es KERNEL")
    void llamadorSinPlanificarRecibeEPERM() {
        Kernel kernel = new Kernel(ppkDePrueba(), MatrizAcceso.porDefecto(),
                new Dominio[]{U, U, U, U, Dominio.ADMIN}, null);

        assertEquals(Kernel.EPERM, kernel.sysPlanifica(0), "A es USUARIO: no puede planificar");
        assertEquals(Kernel.EPERM, kernel.sysPlanifica(4), "E es ADMIN: tampoco puede planificar");
        assertEquals(Kernel.EINVAL, kernel.sysPlanifica(9), "El proceso 9 no existe");
        assertTrue(kernel.sysPlanifica(Kernel.PID_SISTEMA) >= 0, "El reloj del sistema sí puede");
    }

    @Test
    @DisplayName("6. Un proceso INVITADO nunca llega al estado Ejecución")
    void invitadoNuncaEjecuta() {
        PPK ppk = ppkDePrueba();
        Kernel kernel = new Kernel(ppk, MatrizAcceso.porDefecto(),
                new Dominio[]{U, U, U, U, Dominio.INVITADO}, null);

        while (kernel.sysPlanifica(Kernel.PID_SISTEMA) != Kernel.FIN) { }

        for (int[] tramo : ppk.getGantt()) {
            assertFalse(tramo[0] == 4, "E (INVITADO) aparece en el Gantt");
        }
        assertTrue(ppk.getDenegados()[4], "E debe quedar como acceso denegado");
        assertFalse(ppk.getDenegados()[0], "A (USUARIO) no debe quedar denegado");
    }

    @Test
    @DisplayName("7. Si se altera una línea del log cifrado, se detecta")
    void lineaAlteradaSeDetecta() throws Exception {
        CifradorLog log = new CifradorLog();
        log.accept("Mano 1: carta 4, gana B (Full)");
        log.accept("Mano 2: carta 6, gana C (Full)");

        assertEquals("Mano 1: carta 4, gana B (Full)", log.descifrar(0), "Cifrar y descifrar da el mismo texto");

        log.alterar(0);
        assertThrows(AEADBadTagException.class, () -> log.descifrar(0));
        assertTrue(log.esIntegra(1), "La otra línea no debe verse afectada");
    }
}
