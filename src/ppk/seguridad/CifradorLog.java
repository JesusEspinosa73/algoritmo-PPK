package ppk.seguridad;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.Consumer;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import ppk.seguridad.MatrizAcceso.Derecho;
import ppk.seguridad.MatrizAcceso.Dominio;
import ppk.seguridad.MatrizAcceso.Objeto;

/**
 * Log de transiciones cifrado con AES-GCM de 128 bits (Tema 6.7).
 *
 * - Cada línea se cifra con un IV aleatorio de 12 bytes y se guarda como Base64(IV + cifrado).
 * - GCM agrega una etiqueta de autenticación: si alguien cambia un solo byte,
 *   al descifrar se lanza AEADBadTagException y la línea se marca como alterada.
 * - La llave se genera al crear el objeto y solo vive en memoria; nunca se escribe a disco.
 *   Por eso un ppk-log.enc de una corrida anterior ya no se puede descifrar.
 * - Quién ve qué lo decide la matriz de acceso: LEER_DESCIFRADO ve el texto,
 *   LEER ve solo el Base64, y sin derechos no ve nada.
 *
 * Implementa Consumer<String> para conectarse directo al Kernel:
 *     new Kernel(ppk, matriz, dominios, cifrador)
 */
public final class CifradorLog implements Consumer<String> {

    public static final String MARCA_ALTERADA = "[LÍNEA ALTERADA: no pasó la verificación de integridad]";

    private static final String ALGORITMO = "AES/GCM/NoPadding";
    private static final int BITS_LLAVE = 128;
    private static final int BYTES_IV = 12;
    private static final int BITS_ETIQUETA = 128;

    private final SecretKey llave;
    private final SecureRandom azar = new SecureRandom();
    private final List<String> cifradas = new ArrayList<>();   // Base64(IV + cifrado), una por línea

    public CifradorLog() {
        try {
            KeyGenerator generador = KeyGenerator.getInstance("AES");
            generador.init(BITS_LLAVE, azar);
            this.llave = generador.generateKey();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Esta versión de Java no tiene AES", e);
        }
    }

    // ---------- Escribir ----------

    /** Cifra una línea y la agrega al log. La usa el Kernel. */
    @Override
    public synchronized void accept(String linea) {
        cifradas.add(cifrar(linea == null ? "" : linea));
    }

    /** Cuántas líneas tiene el log. */
    public synchronized int tamanio() { return cifradas.size(); }

    // ---------- Leer según la matriz de acceso ----------

    /**
     * Las líneas tal como las puede ver el dominio d:
     * con LEER_DESCIFRADO, el texto (o MARCA_ALTERADA si la alteraron);
     * con solo LEER, el Base64 cifrado; sin derechos, una lista vacía.
     */
    public synchronized List<String> verComo(Dominio d, MatrizAcceso matriz) {
        List<String> vista = new ArrayList<>();
        if (matriz.puede(d, Objeto.LOG, Derecho.LEER_DESCIFRADO)) {
            for (int i = 0; i < cifradas.size(); i++) vista.add(descifrarOMarcar(i));
        } else if (matriz.puede(d, Objeto.LOG, Derecho.LEER)) {
            vista.addAll(cifradas);
        }
        return vista;
    }

    /** Copia de las líneas cifradas (Base64), para mostrar o guardar. */
    public synchronized List<String> getCifradas() { return new ArrayList<>(cifradas); }

    /**
     * Descifra la línea i.
     * @throws AEADBadTagException si la línea fue alterada
     */
    public synchronized String descifrar(int i) throws AEADBadTagException {
        byte[] datos = Base64.getDecoder().decode(cifradas.get(i));
        try {
            Cipher cifrador = Cipher.getInstance(ALGORITMO);
            cifrador.init(Cipher.DECRYPT_MODE, llave, new GCMParameterSpec(BITS_ETIQUETA, datos, 0, BYTES_IV));
            byte[] texto = cifrador.doFinal(datos, BYTES_IV, datos.length - BYTES_IV);
            return new String(texto, StandardCharsets.UTF_8);
        } catch (AEADBadTagException e) {
            throw e;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo descifrar la línea " + i, e);
        }
    }

    /** true si la línea i pasa la verificación de integridad de GCM. */
    public synchronized boolean esIntegra(int i) {
        try {
            descifrar(i);
            return true;
        } catch (AEADBadTagException e) {
            return false;
        }
    }

    // ---------- Demo de integridad ----------

    /** Botón "Alterar línea": cambia un byte del texto cifrado de la línea i (simula un ataque). */
    public synchronized void alterar(int i) {
        byte[] datos = Base64.getDecoder().decode(cifradas.get(i));
        datos[BYTES_IV] ^= 0x01;   // primer byte después del IV
        cifradas.set(i, Base64.getEncoder().encodeToString(datos));
    }

    // ---------- Archivo ----------

    /** Guarda el log cifrado, una línea Base64 por renglón (por ejemplo, ppk-log.enc). */
    public synchronized void guardar(Path archivo) throws IOException {
        Files.write(archivo, cifradas, StandardCharsets.UTF_8);
    }

    // ---------- Internos ----------

    private String cifrar(String linea) {
        try {
            byte[] iv = new byte[BYTES_IV];
            azar.nextBytes(iv);
            Cipher cifrador = Cipher.getInstance(ALGORITMO);
            cifrador.init(Cipher.ENCRYPT_MODE, llave, new GCMParameterSpec(BITS_ETIQUETA, iv));
            byte[] cifrado = cifrador.doFinal(linea.getBytes(StandardCharsets.UTF_8));

            byte[] juntos = new byte[iv.length + cifrado.length];
            System.arraycopy(iv, 0, juntos, 0, iv.length);
            System.arraycopy(cifrado, 0, juntos, iv.length, cifrado.length);
            return Base64.getEncoder().encodeToString(juntos);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo cifrar la línea", e);
        }
    }

    private String descifrarOMarcar(int i) {
        try {
            return descifrar(i);
        } catch (AEADBadTagException e) {
            return MARCA_ALTERADA;
        }
    }
}
