package ppk.interfaz;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.table.DefaultTableModel;

import ppk.kernel.Kernel;
import ppk.metricas.Metricas;
import ppk.modelo.mano;
import ppk.modelo.mazo;
import ppk.modelo.proceso.Estado;
import ppk.planificador.PPK;
import ppk.seguridad.CifradorLog;
import ppk.seguridad.MatrizAcceso;
import ppk.seguridad.MatrizAcceso.Dominio;

/**
 * Ventana de monitoreo de PPK en tiempo real.
 *
 * Hilos:
 * - Reloj (ScheduledExecutorService): llama a kernel.sysPlanifica() cada X ms.
 *   El botón "Siguiente mano" también corre en ese hilo, nunca en el de Swing.
 * - Hilo de Swing (EDT): solo dibuja. Lee el estado con los getters de PPK,
 *   que son synchronized y regresan copias, así que nunca ve una mano a medio jugar.
 */
public class VentanaPPK extends JFrame {

    private static final String[] DOMINIOS = {"USUARIO", "ADMIN", "INVITADO"};
    private static final Color VERDE = new Color(46, 125, 50);
    private static final Color AZUL = new Color(25, 118, 210);
    private static final Color ROJO = new Color(198, 40, 40);
    private static final Color GRIS = new Color(120, 120, 120);
    private static final Color[] COLORES = {
            new Color(66, 133, 244), new Color(234, 67, 53), new Color(251, 188, 5),
            new Color(52, 168, 83), new Color(171, 71, 188), new Color(0, 172, 193),
            new Color(255, 112, 67), new Color(158, 157, 36), new Color(92, 107, 192),
            new Color(240, 98, 146)
    };

    // ---------- Partida actual ----------
    private PPK ppk;
    private Kernel kernel;
    private MatrizAcceso matriz;
    private CifradorLog cifrador;
    private int n, k, sillas;
    private int[] rafaga, llegada;
    private int ultimoResultado = Integer.MIN_VALUE;

    // ---------- Reloj ----------
    private final ScheduledExecutorService reloj = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Reloj-PPK");
        t.setDaemon(true);
        return t;
    });
    private ScheduledFuture<?> tarea;

    // ---------- Configuración ----------
    private final DefaultTableModel modeloConfig = new DefaultTableModel(
            new String[]{"Proceso", "Ráfaga", "Llegada", "Dominio", "Hebras"}, 0) {
        @Override public boolean isCellEditable(int fila, int col) { return col >= 1; }
    };
    private final JTable tablaConfig = new JTable(modeloConfig);
    // Valores iniciales tomados de ppk.properties (los mismos que usa Comparar)
    private final JSpinner spSillas = spinner(PPK.config("sillas", 5), 1, 10);
    private final JSpinner spK = spinner(PPK.config("k", 3), 1, 20);
    private final JSpinner spSemilla = spinner(PPK.config("semilla", 42), 0, 999999);
    private final JSpinner spMin = spinner(PPK.config("cartaMin", 2), 1, 50);
    private final JSpinner spMax = spinner(PPK.config("cartaMax", 8), 1, 50);
    private final JTextField txtCartasFijas = new JTextField(12);

    // ---------- Controles ----------
    private final JButton bIniciar = new JButton("Iniciar");
    private final JButton bPausar = new JButton("Pausar");
    private final JButton bSiguiente = new JButton("Siguiente mano");
    private final JButton bReiniciar = new JButton("Reiniciar");
    private final JComboBox<String> cbVelocidad = new JComboBox<>(new String[]{"250 ms", "500 ms", "1000 ms", "2000 ms"});
    private final JComboBox<String> cbProcesoES = new JComboBox<>();
    private final JSpinner spDuracionES = new JSpinner(new SpinnerNumberModel(5, 1, 50, 1));
    private final JButton bSimularES = new JButton("Simular E/S");
    private final JComboBox<String> cbDominioRevocar = new JComboBox<>(DOMINIOS);
    private final JButton bRevocar = new JButton("Revocar EJECUTAR");
    private final JButton bOtorgar = new JButton("Otorgar EJECUTAR");
    private final JButton bLlamarComoA = new JButton("sysPlanifica() desde A");

    // ---------- Vistas ----------
    private final PanelMesa panelMesa = new PanelMesa();
    private final PanelGantt panelGantt = new PanelGantt();
    private final JLabel lblEjecucion = new JLabel(" ");
    private final JLabel lblHebra = new JLabel(" ");
    private final JLabel lblCarta = new JLabel(" ");
    private final JLabel lblTiempo = new JLabel(" ");
    private final JLabel lblLlamada = new JLabel(" ");
    private final JTextArea txtMetricas = new JTextArea(5, 30);
    private final DefaultTableModel modeloSala = tablaSoloLectura("Sala de espera (FIFO)");
    private final DefaultTableModel modeloBloq = tablaSoloLectura("Bloqueados (E/S hasta t)");
    private final DefaultTableModel modeloTerm = tablaSoloLectura("Terminados");
    private final DefaultListModel<String> modeloLog = new DefaultListModel<>();
    private final JList<String> listaLog = new JList<>(modeloLog);
    private final JComboBox<String> cbVerLogComo = new JComboBox<>(new String[]{"ADMIN", "USUARIO", "INVITADO"});
    private final JButton bAlterar = new JButton("Alterar línea");
    private final JButton bGuardarLog = new JButton("Guardar ppk-log.enc");
    private final JButton bMatriz = new JButton("Ver matriz");

    /** Abre la ventana con los datos de la tabla de la ventana principal. */
    public VentanaPPK(int n, int[] rafaga, int[] llegada) {
        super("PPK - Planificación por Póker (monitor en tiempo real)");
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        // Tamaño que cabe en la pantalla (en laptops de 768 px de alto, 820 se cortaba)
        java.awt.Rectangle pantalla = java.awt.GraphicsEnvironment
                .getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1280, pantalla.width), Math.min(820, pantalla.height));
        setLocationRelativeTo(null);

        for (int i = 0; i < n; i++) {
            modeloConfig.addRow(new Object[]{letra(i), rafaga[i], llegada[i], "USUARIO", 1});
        }
        tablaConfig.getColumnModel().getColumn(3).setCellEditor(new DefaultCellEditor(new JComboBox<>(DOMINIOS)));

        setLayout(new BorderLayout(6, 6));
        add(construirControles(), BorderLayout.NORTH);
        add(construirCentro(), BorderLayout.CENTER);

        conectarAcciones();
        nuevaPartida();

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) { reloj.shutdownNow(); }
        });
    }

    // =====================================================================
    // Construcción de la ventana
    // =====================================================================

    private JPanel construirControles() {
        JPanel fila1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        fila1.add(bIniciar);
        fila1.add(bPausar);
        fila1.add(bSiguiente);
        fila1.add(new JLabel("Velocidad:"));
        cbVelocidad.setSelectedIndex(1);
        fila1.add(cbVelocidad);
        fila1.add(bReiniciar);
        fila1.add(new JLabel("   |   "));
        fila1.add(new JLabel("E/S para"));
        fila1.add(cbProcesoES);
        fila1.add(new JLabel("ticks"));
        fila1.add(spDuracionES);
        fila1.add(bSimularES);

        JPanel fila2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        fila2.add(new JLabel("Matriz de acceso, dominio"));
        fila2.add(cbDominioRevocar);
        fila2.add(bRevocar);
        fila2.add(bOtorgar);
        fila2.add(bMatriz);
        fila2.add(new JLabel("   |   "));
        fila2.add(bLlamarComoA);
        fila2.add(new JLabel("   |   "));
        lblLlamada.setFont(lblLlamada.getFont().deriveFont(Font.BOLD));
        fila2.add(lblLlamada);

        JPanel panel = new JPanel(new GridLayout(2, 1));
        panel.setBorder(BorderFactory.createTitledBorder("Controles"));
        panel.add(fila1);
        panel.add(fila2);
        return panel;
    }

    private JSplitPane construirCentro() {
        // Izquierda: configuración + mesa + Gantt
        JPanel config = new JPanel(new BorderLayout(4, 4));
        config.setBorder(BorderFactory.createTitledBorder("Configuración (se aplica con Reiniciar)"));
        JScrollPane scrollConfig = new JScrollPane(tablaConfig);
        scrollConfig.setPreferredSize(new Dimension(380, 110));
        config.add(scrollConfig, BorderLayout.CENTER);
        JPanel parametros = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        parametros.add(new JLabel("Sillas M"));
        parametros.add(spSillas);
        parametros.add(new JLabel("K"));
        parametros.add(spK);
        parametros.add(new JLabel("Semilla"));
        parametros.add(spSemilla);
        parametros.add(new JLabel("Cartas"));
        parametros.add(spMin);
        parametros.add(new JLabel("a"));
        parametros.add(spMax);
        parametros.add(new JLabel("o fijas (ej. 4,6,2)"));
        parametros.add(txtCartasFijas);
        config.add(parametros, BorderLayout.SOUTH);

        panelMesa.setBorder(BorderFactory.createTitledBorder("Mesa"));
        panelGantt.setBorder(BorderFactory.createTitledBorder("Diagrama de Gantt"));
        panelGantt.setPreferredSize(new Dimension(600, 90));

        JPanel izquierda = new JPanel(new BorderLayout(4, 4));
        izquierda.add(config, BorderLayout.NORTH);
        izquierda.add(panelMesa, BorderLayout.CENTER);
        izquierda.add(panelGantt, BorderLayout.SOUTH);

        // Derecha: ejecución, métricas, colas y log
        JPanel ejecucion = new JPanel(new GridLayout(4, 1));
        ejecucion.setBorder(BorderFactory.createTitledBorder("En ejecución"));
        lblEjecucion.setFont(lblEjecucion.getFont().deriveFont(Font.BOLD, 15f));
        ejecucion.add(lblEjecucion);
        ejecucion.add(lblHebra);
        ejecucion.add(lblCarta);
        ejecucion.add(lblTiempo);

        txtMetricas.setEditable(false);
        txtMetricas.setFont(new Font("Monospaced", Font.PLAIN, 12));
        txtMetricas.setLineWrap(true);
        txtMetricas.setWrapStyleWord(true);
        JScrollPane scrollMetricas = new JScrollPane(txtMetricas);
        scrollMetricas.setBorder(BorderFactory.createTitledBorder("Métricas (procesos terminados)"));

        JPanel arriba = new JPanel(new BorderLayout(4, 4));
        arriba.add(ejecucion, BorderLayout.NORTH);
        arriba.add(scrollMetricas, BorderLayout.CENTER);

        JPanel colas = new JPanel(new GridLayout(1, 3, 4, 4));
        colas.add(new JScrollPane(new JTable(modeloSala)));
        colas.add(new JScrollPane(new JTable(modeloBloq)));
        colas.add(new JScrollPane(new JTable(modeloTerm)));
        colas.setPreferredSize(new Dimension(420, 150));

        listaLog.setFont(new Font("Monospaced", Font.PLAIN, 12));
        JPanel log = new JPanel(new BorderLayout(4, 4));
        log.setBorder(BorderFactory.createTitledBorder("Log de transiciones (cifrado con AES-GCM)"));
        JPanel barraLog = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        barraLog.add(new JLabel("Ver como"));
        barraLog.add(cbVerLogComo);
        barraLog.add(bAlterar);
        barraLog.add(bGuardarLog);
        log.add(barraLog, BorderLayout.NORTH);
        log.add(new JScrollPane(listaLog), BorderLayout.CENTER);

        JPanel abajo = new JPanel(new BorderLayout(4, 4));
        abajo.add(colas, BorderLayout.NORTH);
        abajo.add(log, BorderLayout.CENTER);

        JSplitPane derecha = new JSplitPane(JSplitPane.VERTICAL_SPLIT, arriba, abajo);
        derecha.setResizeWeight(0.35);

        JSplitPane principal = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, izquierda, derecha);
        principal.setResizeWeight(0.55);
        return principal;
    }

    private void conectarAcciones() {
        bIniciar.addActionListener(e -> iniciarReloj());
        bPausar.addActionListener(e -> detenerReloj());
        bSiguiente.addActionListener(e -> { detenerReloj(); reloj.execute(this::jugarUnaMano); });
        bReiniciar.addActionListener(e -> nuevaPartida());
        cbVelocidad.addActionListener(e -> { if (tarea != null) iniciarReloj(); });

        bSimularES.addActionListener(e -> {
            int p = cbProcesoES.getSelectedIndex();
            if (p < 0) return;
            kernel.simularES(p, (Integer) spDuracionES.getValue());
            refrescar();
        });
        bRevocar.addActionListener(e -> {
            kernel.revocarEjecutar(Dominio.valueOf((String) cbDominioRevocar.getSelectedItem()));
            refrescar();
        });
        bOtorgar.addActionListener(e -> {
            kernel.otorgarEjecutar(Dominio.valueOf((String) cbDominioRevocar.getSelectedItem()));
            refrescar();
        });
        bMatriz.addActionListener(e -> {
            JTextArea area = new JTextArea(matriz.comoTabla());
            area.setFont(new Font("Monospaced", Font.PLAIN, 12));
            area.setEditable(false);
            JOptionPane.showMessageDialog(this, new JScrollPane(area), "Matriz de acceso", JOptionPane.PLAIN_MESSAGE);
        });
        bLlamarComoA.addActionListener(e -> reloj.execute(() -> {
            int r = kernel.sysPlanifica(0);   // el proceso A (USUARIO) intenta planificar
            ultimoResultado = r;
            SwingUtilities.invokeLater(this::refrescar);
        }));

        cbVerLogComo.addActionListener(e -> refrescar());
        bAlterar.addActionListener(e -> {
            int i = listaLog.getSelectedIndex();
            if (i < 0) {
                JOptionPane.showMessageDialog(this, "Selecciona una línea del log.");
                return;
            }
            cifrador.alterar(i);
            refrescar();
        });
        bGuardarLog.addActionListener(e -> {
            Path archivo = Paths.get("ppk-log.enc").toAbsolutePath();
            try {
                cifrador.guardar(archivo);
                JOptionPane.showMessageDialog(this, "Log cifrado guardado en:\n" + archivo);
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this, "No se pudo guardar: " + ex.getMessage());
            }
        });
    }

    // =====================================================================
    // Partida y reloj
    // =====================================================================

    /** Crea PPK, la matriz, el log y el Kernel con la configuración de la tabla. */
    private void nuevaPartida() {
        detenerReloj();
        if (tablaConfig.isEditing()) tablaConfig.getCellEditor().stopCellEditing();
        try {
            n = modeloConfig.getRowCount();
            rafaga = new int[n];
            llegada = new int[n];
            Dominio[] dominios = new Dominio[n];
            int[] hebras = new int[n];
            for (int i = 0; i < n; i++) {
                rafaga[i] = Integer.parseInt(modeloConfig.getValueAt(i, 1).toString().trim());
                llegada[i] = Integer.parseInt(modeloConfig.getValueAt(i, 2).toString().trim());
                dominios[i] = Dominio.valueOf(modeloConfig.getValueAt(i, 3).toString());
                hebras[i] = Integer.parseInt(modeloConfig.getValueAt(i, 4).toString().trim());
                if (rafaga[i] <= 0 || llegada[i] < 0 || hebras[i] < 1) throw new NumberFormatException();
            }
            sillas = (Integer) spSillas.getValue();
            k = (Integer) spK.getValue();

            mazo mazo = crearMazo();
            ppk = new PPK(n, rafaga, llegada, sillas, k, mazo);
            for (int i = 0; i < n; i++) ppk.setHebras(i, hebras[i]);

            matriz = MatrizAcceso.porDefecto();
            cifrador = new CifradorLog();
            kernel = new Kernel(ppk, matriz, dominios, cifrador);
            ultimoResultado = Integer.MIN_VALUE;

            cbProcesoES.removeAllItems();
            for (int i = 0; i < n; i++) cbProcesoES.addItem(letra(i));
            refrescar();
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(this,
                    "Revisa la configuración: ráfaga > 0, llegada >= 0, hebras >= 1 y cartas válidas.\n" + ex.getMessage());
        }
    }

    /** Mazo aleatorio con semilla, o con cartas fijas si se escribieron (para el caso manual). */
    private mazo crearMazo() {
        String texto = txtCartasFijas.getText().trim();
        if (!texto.isEmpty()) {
            String[] partes = texto.split("[,\\s]+");
            int[] cartas = new int[partes.length];
            for (int i = 0; i < partes.length; i++) cartas[i] = Integer.parseInt(partes[i]);
            return new MazoFijo(cartas);
        }
        int min = (Integer) spMin.getValue(), max = (Integer) spMax.getValue();
        if (min > max) throw new IllegalArgumentException("La carta mínima no puede ser mayor que la máxima");
        return new mazo((Integer) spSemilla.getValue(), min, max);
    }

    private void iniciarReloj() {
        detenerReloj();
        long ms = Long.parseLong(((String) cbVelocidad.getSelectedItem()).replace(" ms", ""));
        tarea = reloj.scheduleAtFixedRate(this::jugarUnaMano, 0, ms, TimeUnit.MILLISECONDS);
    }

    private void detenerReloj() {
        if (tarea != null) {
            tarea.cancel(false);
            tarea = null;
        }
    }

    /** Corre en el hilo del reloj, nunca en el de Swing. */
    private void jugarUnaMano() {
        int r = kernel.sysPlanifica(Kernel.PID_SISTEMA);
        ultimoResultado = r;
        if (r == Kernel.FIN) {
            ScheduledFuture<?> t = tarea;
            if (t != null) t.cancel(false);
        }
        SwingUtilities.invokeLater(this::refrescar);
    }

    // =====================================================================
    // Dibujo (solo en el hilo de Swing)
    // =====================================================================

    private void refrescar() {
        Estado[] estados = ppk.getEstados();
        int[] fichas = ppk.getFichas();
        int[] perdidas = ppk.getPerdidas();
        int[] finES = ppk.getFinES();
        boolean[] denegados = ppk.getDenegados();
        int[] fin = ppk.getFin();
        int enEjec = ppk.getEnEjecucion();
        int carta = ppk.getCartaActual();
        int tiempo = ppk.getTiempo();
        List<int[]> gantt = ppk.getGantt();

        // Llamada al sistema
        lblLlamada.setText(ultimoResultado == Integer.MIN_VALUE
                ? "sysPlanifica(): sin llamadas todavía"
                : "Última sysPlanifica(): " + Kernel.describir(ultimoResultado));
        lblLlamada.setForeground(ultimoResultado < 0 && ultimoResultado != Kernel.FIN
                && ultimoResultado != Integer.MIN_VALUE ? ROJO : VERDE);

        // En ejecución
        boolean fin_ = ppk.termino();
        if (fin_) {
            lblEjecucion.setText("Terminaron todos los procesos");
        } else if (enEjec >= 0) {
            lblEjecucion.setText("Último ganador: " + letra(enEjec) + "  (" + kernel.getDominio(enEjec) + ")");
        } else {
            lblEjecucion.setText("CPU ociosa");
        }
        int hebra = ppk.getHebraActual();
        lblHebra.setText(enEjec >= 0 && hebra >= 0
                ? "Hebra en turno: " + letra(enEjec) + " · hebra " + (hebra + 1) + " de " + ppk.getHebras()[enEjec]
                : "Hebra en turno: -");
        lblCarta.setText("Carta de la mano: " + (carta > 0 ? carta : "-") + "     K = " + k + "     Sillas = " + sillas);
        lblTiempo.setText("Tiempo: t = " + tiempo + "     Modo: " + (kernel.isModoKernel() ? "kernel" : "usuario"));

        // Mesa y Gantt
        panelMesa.actualizar(ppk.getMesa(), fichas, perdidas, carta, enEjec);
        panelGantt.actualizar(gantt);

        // Colas
        modeloSala.setRowCount(0);
        for (int p : ppk.getSala()) modeloSala.addRow(new Object[]{letra(p) + "  f=" + fichas[p]});
        modeloBloq.setRowCount(0);
        modeloTerm.setRowCount(0);
        for (int i = 0; i < n; i++) {
            if (estados[i] == Estado.BLOQUEADO) modeloBloq.addRow(new Object[]{letra(i) + "  hasta t=" + finES[i]});
            if (estados[i] == Estado.TERMINADO) {
                modeloTerm.addRow(new Object[]{letra(i) + (denegados[i] ? "  acceso denegado" : "  fin t=" + fin[i])});
            }
        }

        // Métricas: solo cuentan los terminados que no fueron denegados
        boolean[] noCuentan = new boolean[n];
        int terminadosOk = 0;
        for (int i = 0; i < n; i++) {
            noCuentan[i] = estados[i] != Estado.TERMINADO || denegados[i];
            if (!noCuentan[i]) terminadosOk++;
        }
        if (terminadosOk == 0) {
            txtMetricas.setText("Todavía no termina ningún proceso.");
        } else {
            Metricas m = new Metricas(fin, llegada, rafaga, gantt, noCuentan);
            int nDenegados = 0;
            for (boolean d : denegados) if (d) nDenegados++;
            // El resumen de Metricas cuenta como "excluidos" también a los que no han terminado;
            // aquí se muestran por separado.
            String resumen = m.resumen().split("\\R")[0] + "\n" + m.resumen().split("\\R")[1];
            txtMetricas.setText(String.format(
                    "Procesos terminados: %d de %d   |   Acceso denegado: %d%n%s",
                    terminadosOk, n, nDenegados, resumen));
        }

        // Log según el dominio elegido
        Dominio vista = Dominio.valueOf((String) cbVerLogComo.getSelectedItem());
        int seleccion = listaLog.getSelectedIndex();
        modeloLog.clear();
        List<String> lineas = cifrador.verComo(vista, matriz);
        if (lineas.isEmpty() && cifrador.tamanio() > 0) {
            modeloLog.addElement("(" + vista + " no tiene permiso para leer el log)");
        } else {
            for (String linea : lineas) modeloLog.addElement(linea);
        }
        if (seleccion >= 0 && seleccion < modeloLog.size()) listaLog.setSelectedIndex(seleccion);
        if (seleccion < 0 && !modeloLog.isEmpty()) listaLog.ensureIndexIsVisible(modeloLog.size() - 1);
    }

    // =====================================================================
    // Paneles dibujados
    // =====================================================================

    /** La mesa: sillas alrededor, la carta al centro y la mano de cada jugador. */
    private class PanelMesa extends JPanel {
        private List<Integer> mesa = List.of();
        private int[] fichas = new int[0], perdidas = new int[0];
        private int carta, ganador = -1;

        void actualizar(List<Integer> mesa, int[] fichas, int[] perdidas, int carta, int ganador) {
            this.mesa = mesa;
            this.fichas = fichas;
            this.perdidas = perdidas;
            this.carta = carta;
            this.ganador = ganador;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0;
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            int cx = w / 2, cy = h / 2 + 6;
            int rx = Math.max(120, w / 2 - 110), ry = Math.max(70, h / 2 - 70);

            // Mesa
            g.setColor(new Color(27, 94, 32));
            g.fillOval(cx - rx + 40, cy - ry + 30, 2 * rx - 80, 2 * ry - 60);
            g.setColor(new Color(121, 85, 72));
            g.setStroke(new BasicStroke(6));
            g.drawOval(cx - rx + 40, cy - ry + 30, 2 * rx - 80, 2 * ry - 60);

            // Carta al centro
            g.setStroke(new BasicStroke(2));
            g.setColor(Color.WHITE);
            g.fillRoundRect(cx - 28, cy - 40, 56, 80, 10, 10);
            g.setColor(Color.DARK_GRAY);
            g.drawRoundRect(cx - 28, cy - 40, 56, 80, 10, 10);
            g.setFont(getFont().deriveFont(Font.BOLD, 30f));
            centrar(g, carta > 0 ? String.valueOf(carta) : "?", cx, cy + 11);
            g.setFont(getFont().deriveFont(Font.PLAIN, 11f));
            g.setColor(Color.WHITE);
            centrar(g, "carta = quantum", cx, cy + 56);

            // Sillas
            for (int s = 0; s < sillas; s++) {
                double ang = -Math.PI / 2 + 2 * Math.PI * s / sillas;
                int sx = cx + (int) (rx * Math.cos(ang)), sy = cy + (int) (ry * Math.sin(ang));
                int bw = 150, bh = 66;
                int x0 = sx - bw / 2, y0 = sy - bh / 2;
                if (s < mesa.size()) {
                    int p = mesa.get(s);
                    boolean allIn = perdidas[p] >= k;
                    g.setColor(allIn ? new Color(255, 236, 179) : Color.WHITE);
                    g.fillRoundRect(x0, y0, bw, bh, 12, 12);
                    g.setColor(allIn ? new Color(245, 124, 0) : AZUL);
                    g.setStroke(new BasicStroke(allIn ? 3 : 2));
                    g.drawRoundRect(x0, y0, bw, bh, 12, 12);
                    g.setColor(COLORES[p % COLORES.length]);
                    g.fillOval(x0 + 8, y0 + 8, 22, 22);
                    g.setColor(Color.WHITE);
                    g.setFont(getFont().deriveFont(Font.BOLD, 13f));
                    centrar(g, letra(p), x0 + 19, y0 + 24);
                    g.setColor(Color.BLACK);
                    g.setFont(getFont().deriveFont(Font.PLAIN, 12f));
                    g.drawString("f = " + fichas[p] + " · m = " + perdidas[p], x0 + 36, y0 + 24);
                    g.setFont(getFont().deriveFont(Font.BOLD, 12f));
                    g.setColor(allIn ? new Color(230, 81, 0) : GRIS);
                    g.drawString(manoDe(p, allIn), x0 + 10, y0 + 52);
                } else {
                    g.setColor(new Color(255, 255, 255, 60));
                    g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND,
                            1, new float[]{5, 5}, 0));
                    g.drawRoundRect(x0, y0, bw, bh, 12, 12);
                    g.setColor(GRIS);
                    g.setFont(getFont().deriveFont(Font.ITALIC, 12f));
                    centrar(g, "silla libre", sx, sy + 4);
                }
            }

            // Leyenda
            g.setFont(getFont().deriveFont(Font.PLAIN, 11f));
            g.setColor(GRIS);
            g.drawString("Contorno naranja = ALL-IN (m ≥ K). La mano se evalúa contra la última carta.", 10, h - 8);
        }

        // "Full · 1" o "ALL-IN" según la carta actual
        private String manoDe(int p, boolean allIn) {
            if (allIn) return "ALL-IN (m = " + perdidas[p] + ")";
            if (carta <= 0) return "esperando carta";
            int clase = mano.clase(fichas[p], carta);
            return mano.NOMBRES[clase] + " · dif " + Math.abs(carta - fichas[p]);
        }

        private void centrar(Graphics2D g, String texto, int x, int y) {
            FontMetrics fm = g.getFontMetrics();
            g.drawString(texto, x - fm.stringWidth(texto) / 2, y);
        }
    }

    /** Gantt compacto: un bloque de color por tramo; gris = CPU ociosa. */
    private class PanelGantt extends JPanel {
        private List<int[]> gantt = List.of();

        void actualizar(List<int[]> gantt) {
            this.gantt = gantt;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0;
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int total = 1;
            for (int[] t : gantt) if (t[0] >= 0) total = Math.max(total, t[2]);
            int x0 = 12, ancho = getWidth() - 24, y = 26, alto = 30;
            g.setFont(getFont().deriveFont(Font.PLAIN, 11f));
            for (int[] t : gantt) {
                int ini = Math.min(t[1], total), fin = Math.min(t[2], total);
                if (fin <= ini) continue;
                int a = x0 + ini * ancho / total, b = x0 + fin * ancho / total;
                g.setColor(t[0] < 0 ? new Color(200, 200, 200) : COLORES[t[0] % COLORES.length]);
                g.fillRect(a, y, Math.max(1, b - a), alto);
                g.setColor(Color.WHITE);
                g.drawRect(a, y, Math.max(1, b - a), alto);
                g.setColor(t[0] < 0 ? GRIS : Color.WHITE);
                if (b - a > 14) g.drawString(t[0] < 0 ? "-" : letra(t[0]), a + (b - a) / 2 - 4, y + 19);
                g.setColor(Color.DARK_GRAY);
                g.drawString(String.valueOf(ini), a, y + alto + 13);
            }
            if (!gantt.isEmpty()) {
                g.setColor(Color.DARK_GRAY);
                g.drawString(String.valueOf(total), x0 + ancho - 10, y + alto + 13);
            }
        }
    }

    // =====================================================================
    // Utilidades
    // =====================================================================

    /** Mazo con una lista fija de cartas, para reproducir el caso manual. */
    private static class MazoFijo extends mazo {
        private final int[] cartas;
        private int siguiente = 0;

        MazoFijo(int[] cartas) {
            super(0, 1, 1);
            if (cartas.length == 0) throw new IllegalArgumentException("Escribe al menos una carta");
            this.cartas = cartas.clone();
        }

        @Override
        public int sacar() {
            int c = cartas[siguiente % cartas.length];   // si se acaban, vuelve a empezar
            siguiente++;
            return c;
        }
    }

    /** Spinner con un valor inicial que, si viene fuera de rango en ppk.properties, se ajusta al límite. */
    private static JSpinner spinner(int valor, int min, int max) {
        return new JSpinner(new SpinnerNumberModel(Math.max(min, Math.min(max, valor)), min, max, 1));
    }

    private static DefaultTableModel tablaSoloLectura(String titulo) {
        return new DefaultTableModel(new String[]{titulo}, 0) {
            @Override public boolean isCellEditable(int fila, int col) { return false; }
        };
    }

    private static String letra(int i) {
        return String.valueOf((char) ('A' + i));
    }

    /** Para probar la ventana sola, con el caso de la demo de Jesús. */
    public static void main(String[] args) {
        int[] rafaga = {3, 8, 3, 3, 3, 3, 3, 3, 3, 3};
        int[] llegada = {0, 1, 3, 6, 9, 12, 15, 18, 21, 24};
        SwingUtilities.invokeLater(() -> new VentanaPPK(rafaga.length, rafaga, llegada).setVisible(true));
    }
}