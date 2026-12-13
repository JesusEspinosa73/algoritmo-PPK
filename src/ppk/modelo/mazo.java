package ppk.modelo;
import java.util.Random;
public class mazo
{
    private final Random mazo;
    private final int min, max;

    public mazo(long semilla, int min, int max) {
        this.mazo = new Random(semilla);   // el mazo se baraja con la semilla
        this.min = min;
        this.max = max;
    }

    public int sacar()
    {
        return min + mazo.nextInt(max - min + 1);
    }
}
