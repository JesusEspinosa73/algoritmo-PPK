package ppk.seguridad;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;


public class MatrizAcceso
{
    public enum Dominio { KERNEL, ADMIN, USUARIO, INVITADO }
    public enum Objeto { CPU, LOG, CONFIGURACION }
    public enum Derecho { PLANIFICAR, EJECUTAR, LEER, LEER_DESCIFRADO, MODIFICAR }

    // ConcurrentHashMap
    private final Map<Objeto, Map<Dominio, Set<Derecho>>> acl = new ConcurrentHashMap<>();

    // Matriz vacia: nadie tiene ningun derecho
    public MatrizAcceso() { }






    // Matriz con la tabla de arriba
    public static MatrizAcceso porDefecto() {
        MatrizAcceso m = new MatrizAcceso();
        m.otorgar(Dominio.KERNEL, Objeto.CPU, Derecho.PLANIFICAR, Derecho.EJECUTAR);

        m.otorgar(Dominio.KERNEL, Objeto.LOG, Derecho.LEER, Derecho.LEER_DESCIFRADO);
        m.otorgar(Dominio.KERNEL, Objeto.CONFIGURACION, Derecho.LEER, Derecho.MODIFICAR);


        m.otorgar(Dominio.ADMIN, Objeto.CPU, Derecho.EJECUTAR);
        m.otorgar(Dominio.ADMIN, Objeto.LOG, Derecho.LEER, Derecho.LEER_DESCIFRADO);

        m.otorgar(Dominio.ADMIN, Objeto.CONFIGURACION, Derecho.LEER, Derecho.MODIFICAR);

        m.otorgar(Dominio.USUARIO, Objeto.CPU, Derecho.EJECUTAR);

        m.otorgar(Dominio.USUARIO, Objeto.LOG, Derecho.LEER);
        m.otorgar(Dominio.USUARIO, Objeto.CONFIGURACION, Derecho.LEER);

        m.otorgar(Dominio.INVITADO, Objeto.CONFIGURACION, Derecho.LEER);
        return m;
    }

    // Da uno o varios derechos a un dominio sobre un objeto
    public void otorgar(Dominio d, Objeto o, Derecho... derechos) {
        Set<Derecho> celda = acl.computeIfAbsent(o, x -> new ConcurrentHashMap<>())
                .computeIfAbsent(d, x -> ConcurrentHashMap.newKeySet());
        for (Derecho r : derechos) celda.add(r);
    }

    // Quita un derecho (por ejemplo, el boton "Revocar permiso")
    public void revocar(Dominio d, Objeto o, Derecho r) {
        Map<Dominio, Set<Derecho>> columna = acl.get(o);
        if (columna != null && columna.get(d) != null) columna.get(d).remove(r);
    }

    // Responde si el dominio d tiene el derecho r sobre el objeto o
    public boolean puede(Dominio d, Objeto o, Derecho r) {
        Map<Dominio, Set<Derecho>> columna = acl.get(o);
        if (columna == null) return false;
        Set<Derecho> celda = columna.get(d);
        return celda != null && celda.contains(r);
    }

    // Igual que puede(), pero lanza una excepcion si no tiene el derecho
    public void validar(Dominio d, Objeto o, Derecho r) {
        if (!puede(d, o, r)) {
            throw new SecurityException("Acceso denegado: " + d + " no tiene " + r + " sobre " + o);
        }
    }







    // La matriz como texto, para mostrarla en la ventana o en el log
    public String comoTabla() {
        StringBuilder sb = new StringBuilder(String.format("%-10s", "Dominio"));
        for (Objeto o : Objeto.values()) sb.append(String.format("%-28s", o));
        sb.append("\n");
        for (Dominio d : Dominio.values()) {
            sb.append(String.format("%-10s", d));
            for (Objeto o : Objeto.values()) {
                StringBuilder celda = new StringBuilder();
                for (Derecho r : Derecho.values()) {
                    if (puede(d, o, r)) celda.append(celda.length() > 0 ? ", " : "").append(r.name().toLowerCase());
                }
                sb.append(String.format("%-28s", celda.length() > 0 ? celda : "-"));
            }
            sb.append("\n");
        }
        return sb.toString();
    }
}
