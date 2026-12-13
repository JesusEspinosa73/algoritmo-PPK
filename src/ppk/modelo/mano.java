package ppk.modelo;
    // Ranking de manos: Escalera real (0) > Full (1) > Par (2)
    public class mano
    {
        public static final String[] NOMBRES = {"EscaleraReal", "Full", "Par"};

        // Compara lo que le falta al proceso (fichas) contra la carta
        public static int clase(int fichas, int carta) {
            if (fichas == carta) return 0;      // termina justo
            return fichas < carta ? 1 : 2;      // 1: termina y sobra, 2: no le alcanza
        }

        // ¿La mano del proceso a es mejor que la del proceso b?
        // Desempates: clase, diferencia con la carta, más manos perdidas, menor número
        public static boolean esMejor(int a, int b, int[] fichas, int[] perdidas, int carta)
        {
            int claseA = clase(fichas[a], carta), claseB = clase(fichas[b], carta);

            if (claseA != claseB) return claseA < claseB;

            int difA = Math.abs(carta - fichas[a]), difB = Math.abs(carta - fichas[b]);

            if (difA != difB) return difA < difB;

            if (perdidas[a] != perdidas[b]) return perdidas[a] > perdidas[b];

            return a < b;
        }
}
