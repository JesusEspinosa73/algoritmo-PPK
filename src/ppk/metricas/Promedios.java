package ppk.metricas;

public class Promedios {
    private int n;
    private int[] fin, llegada, rafaga;

    public Promedios(int n, int[] fin, int[] llegada, int[] rafaga) {
        this.n = n; this.fin = fin; this.llegada = llegada; this.rafaga = rafaga;
    }

    public int espera(int i) { return fin[i] - llegada[i] - rafaga[i]; }
    public int retorno(int i) { return fin[i]; } // RETORNO_RESTA_LLEGADA = false

    public double promEspera() {
        int suma = 0;
        for (int i = 0; i < n; i++) suma += espera(i);
        return (double) suma / n;
    }

    public double promRetorno() {
        int suma = 0;
        for (int i = 0; i < n; i++) suma += retorno(i);
        return (double) suma / n;
    }
}