package ppk.interfaz;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.List;

import ppk.metricas.Metricas;
import ppk.metricas.Promedios;
import ppk.planificador.LogicaYGantt;

public class Ventana extends JFrame {

    static final String[] NOMBRES = {
            "FIFO", "LIFO", "SJF", "Prioridad", "SJF con prioridad",
            "Round Robin", "Round Robin con prioridad", "PPK (Poker)"   // PPK: nuevo algoritmo (indice 7)
    };

    int n, quantum;
    int[] rafaga, llegada, prioridad, fin;
    List<int[]> gantt;
    int algoritmoSeleccionado = -1;

    // Componentes de interfaz
    JToggleButton bEstatico = new JToggleButton("Estatico", true);
    JToggleButton bDinamico = new JToggleButton("Dinamico");
    JComboBox<Integer> cbCantidad = new JComboBox<>(new Integer[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10});
    JComboBox<Integer> cbQuantum = new JComboBox<>(new Integer[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10});

    DefaultTableModel modeloDatos = new DefaultTableModel(new String[]{"Trabajo", "Raf. CPU", "T. llegada", "Prioridad"}, 0) {
        public boolean isCellEditable(int fila, int columna) {
            return bDinamico.isSelected() && columna != 0;
        }
    };

    JTable tablaDatos = new JTable(modeloDatos);
    JTextArea textoResultados = new JTextArea();
    JTextArea textoGantt = new JTextArea();
    JLabel lblAlgoritmo = new JLabel("Elige un algoritmo y presiona 'Ejecutar algoritmo'");
    JLabel lblPromRetorno = new JLabel(" ");
    JLabel lblPromEspera = new JLabel(" ");
    CardLayout cartas = new CardLayout();
    JPanel areaGantt = new JPanel(cartas);
    ButtonGroup grupoAlgoritmos = new ButtonGroup();

    public Ventana() {
        super("Planificacion de procesos");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1150, 720);
        setLocationRelativeTo(null);

        // --- Area Superior (Gantt y Logo) ---
        JButton bDiagrama = new JButton("Diagrama de Gantt");
        bDiagrama.addActionListener(e -> mostrarDiagrama());
        JPanel conBoton = new JPanel(new GridBagLayout());
        conBoton.add(bDiagrama);

        textoGantt.setEditable(false);
        textoGantt.setLineWrap(true);
        textoGantt.setWrapStyleWord(true);
        textoGantt.setFont(new Font("Monospaced", Font.PLAIN, 18));
        textoGantt.setMargin(new Insets(10, 15, 10, 15));

        areaGantt.setBorder(BorderFactory.createTitledBorder("Diagrama de Gantt"));
        areaGantt.setPreferredSize(new Dimension(680, 140));
        areaGantt.add(conBoton, "boton");
        areaGantt.add(new JScrollPane(textoGantt), "diagrama");

        // Panel superior derecho con la imagen tesh.png y los nombres
        JPanel panelLogo = new JPanel();
        panelLogo.setLayout(new BoxLayout(panelLogo, BoxLayout.Y_AXIS));
        panelLogo.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        JLabel lblLogo = new JLabel();
        try {
            ImageIcon iconoOriginal = new ImageIcon(getClass().getResource("tesh.png"));
            Image imagenEscalada = iconoOriginal.getImage().getScaledInstance(140, 50, Image.SCALE_SMOOTH);
            lblLogo.setIcon(new ImageIcon(imagenEscalada));
        } catch (Exception e) {
            lblLogo.setText("TESH HUIXQUILUCAN");
            lblLogo.setFont(new Font("Arial", Font.BOLD, 14));
            lblLogo.setForeground(new Color(0, 128, 0));
        }

        JLabel lblAutor1 = new JLabel("JOSE DE JESUS RAMIREZ ESPINOSA");
        JLabel lblAutor2 = new JLabel("CARLOS PEREZ SANCHEZ");

        lblLogo.setAlignmentX(Component.CENTER_ALIGNMENT);
        lblAutor1.setAlignmentX(Component.CENTER_ALIGNMENT);
        lblAutor2.setAlignmentX(Component.CENTER_ALIGNMENT);

        panelLogo.add(lblLogo);
        panelLogo.add(Box.createVerticalStrut(5));
        panelLogo.add(lblAutor1);
        panelLogo.add(lblAutor2);

        JPanel panelSuperior = new JPanel(new BorderLayout());
        panelSuperior.add(areaGantt, BorderLayout.CENTER);
        panelSuperior.add(panelLogo, BorderLayout.EAST);

        // --- Panel Izquierdo (Datos y Controles) ---
        ButtonGroup grupoModo = new ButtonGroup();
        grupoModo.add(bEstatico);
        grupoModo.add(bDinamico);
        cbCantidad.setEnabled(false);
        cbCantidad.setSelectedItem(4);
        cbQuantum.setSelectedItem(2);

        JPanel izquierda = new JPanel();
        izquierda.setLayout(new BoxLayout(izquierda, BoxLayout.Y_AXIS));
        izquierda.setBorder(BorderFactory.createTitledBorder("Datos"));
        izquierda.add(bEstatico);
        izquierda.add(Box.createVerticalStrut(6));
        izquierda.add(bDinamico);
        izquierda.add(Box.createVerticalStrut(15));
        izquierda.add(new JLabel("Cantidad (maximo 10)"));
        izquierda.add(cbCantidad);
        izquierda.add(Box.createVerticalStrut(15));
        izquierda.add(new JLabel("Quantum"));
        izquierda.add(cbQuantum);
        izquierda.add(Box.createVerticalGlue());

        for (Component c : izquierda.getComponents()) {
            ((JComponent) c).setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        // --- Panel Derecho (Algoritmos, Tabla y Boton Ejecutar) ---
        JPanel algoritmos = new JPanel(new GridBagLayout());
        algoritmos.setBorder(BorderFactory.createTitledBorder("Algoritmos"));
        agregarBotonAlgoritmo(algoritmos, 0, 0, 0, 1);
        agregarBotonAlgoritmo(algoritmos, 1, 0, 1, 1);
        agregarBotonAlgoritmo(algoritmos, 6, 1, 0, 2);
        agregarBotonAlgoritmo(algoritmos, 2, 2, 0, 1);
        agregarBotonAlgoritmo(algoritmos, 4, 2, 1, 1);
        agregarBotonAlgoritmo(algoritmos, 3, 3, 0, 1);
        agregarBotonAlgoritmo(algoritmos, 5, 3, 1, 1);
        agregarBotonAlgoritmo(algoritmos, 7, 4, 0, 2);   // PPK: boton en la fila 4, ocupa 2 columnas

        JScrollPane scrollDatos = new JScrollPane(tablaDatos);
        scrollDatos.setBorder(BorderFactory.createTitledBorder("Tabla de datos"));

        JButton bEjecutar = new JButton("Ejecutar algoritmo");
        bEjecutar.setFont(new Font("Arial", Font.BOLD, 12));
        bEjecutar.addActionListener(e -> {
            if (algoritmoSeleccionado == -1) {
                JOptionPane.showMessageDialog(this, "Por favor, selecciona un algoritmo primero.");
                return;
            }
            mostrar(algoritmoSeleccionado);
        });

        JPanel panelSurDerecha = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        panelSurDerecha.add(bEjecutar);

        JPanel derecha = new JPanel(new BorderLayout());
        derecha.setPreferredSize(new Dimension(450, 350));
        derecha.add(algoritmos, BorderLayout.NORTH);
        derecha.add(scrollDatos, BorderLayout.CENTER);
        derecha.add(panelSurDerecha, BorderLayout.SOUTH);

        // --- Panel Central (Resultados) ---
        textoResultados.setEditable(false);
        textoResultados.setLineWrap(true);
        textoResultados.setWrapStyleWord(true);
        textoResultados.setFont(new Font("Monospaced", Font.PLAIN, 13));
        textoResultados.setMargin(new Insets(8, 8, 8, 8));

        JButton bComparar = new JButton("Comparar y mejor algoritmo");
        bComparar.addActionListener(e -> comparar());

        JPanel promedios = new JPanel(new GridLayout(2, 1));
        promedios.add(lblPromRetorno);
        promedios.add(lblPromEspera);

        // Abre el monitor de PPK en tiempo real con los datos de la tabla
        JButton bMonitorPPK = new JButton("Monitor PPK en vivo");
        bMonitorPPK.addActionListener(e -> {
            if (!leerTablaParaComparar()) return;
            new VentanaPPK(n, rafaga.clone(), llegada.clone()).setVisible(true);
        });

        JPanel botonComparar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        botonComparar.add(bComparar);
        botonComparar.add(bMonitorPPK);

        JPanel abajoResultados = new JPanel(new BorderLayout());
        abajoResultados.add(promedios, BorderLayout.NORTH);
        abajoResultados.add(botonComparar, BorderLayout.CENTER);

        JPanel centro = new JPanel(new BorderLayout());
        centro.setBorder(BorderFactory.createTitledBorder("Resultados"));
        centro.add(lblAlgoritmo, BorderLayout.NORTH);
        centro.add(new JScrollPane(textoResultados), BorderLayout.CENTER);
        centro.add(abajoResultados, BorderLayout.SOUTH);

        // --- Ensamblaje Final ---
        JPanel abajo = new JPanel(new BorderLayout());
        abajo.add(izquierda, BorderLayout.WEST);
        abajo.add(centro, BorderLayout.CENTER);
        abajo.add(derecha, BorderLayout.EAST);

        add(panelSuperior, BorderLayout.NORTH);
        add(abajo, BorderLayout.CENTER);

        bEstatico.addActionListener(e -> cambiarModo());
        bDinamico.addActionListener(e -> cambiarModo());
        cbCantidad.addActionListener(e -> ajustarFilas());

        cargarEstatico();
    }

    void agregarBotonAlgoritmo(JPanel panel, int alg, int fila, int columna, int ancho) {
        JToggleButton b = new JToggleButton(NOMBRES[alg]);
        grupoAlgoritmos.add(b);
        b.addActionListener(e -> algoritmoSeleccionado = alg);

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = columna;
        c.gridy = fila;
        c.gridwidth = ancho;
        c.weightx = ancho == 2 ? 3 : columna + 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(3, 3, 3, 3);
        panel.add(b, c);
    }

    String letra(int i) {
        return String.valueOf((char) ('A' + i));
    }

    void cargarEstatico() {
        int[][] datos = {{5, 0, 3}, {3, 1, 1}, {8, 2, 4}, {6, 3, 2}};
        modeloDatos.setRowCount(0);
        for (int i = 0; i < datos.length; i++) {
            modeloDatos.addRow(new Object[]{letra(i), datos[i][0], datos[i][1], datos[i][2]});
        }
        cbCantidad.setSelectedItem(datos.length);
    }

    void cambiarModo() {
        cbCantidad.setEnabled(bDinamico.isSelected());
        if (bEstatico.isSelected()) {
            cargarEstatico();
        } else {
            ajustarFilas();
        }
    }

    void ajustarFilas() {
        if (!bDinamico.isSelected()) return;
        if (tablaDatos.isEditing()) tablaDatos.getCellEditor().stopCellEditing();
        int cant = (int) cbCantidad.getSelectedItem();
        modeloDatos.setRowCount(0);
        for (int i = 0; i < cant; i++) {
            modeloDatos.addRow(new Object[]{letra(i), "", "", ""});
        }
    }

    boolean leerTabla(int alg) {
        if (tablaDatos.isEditing()) tablaDatos.getCellEditor().stopCellEditing();
        n = modeloDatos.getRowCount();
        rafaga = new int[n];
        llegada = new int[n];
        prioridad = new int[n];

        boolean requierePrioridad = (alg == 3 || alg == 4 || alg == 6);

        try {
            for (int i = 0; i < n; i++) {
                Object valRafaga = modeloDatos.getValueAt(i, 1);
                Object valLlegada = modeloDatos.getValueAt(i, 2);
                Object valPrioridad = modeloDatos.getValueAt(i, 3);

                if (valRafaga == null || valLlegada == null ||
                        valRafaga.toString().trim().isEmpty() ||
                        valLlegada.toString().trim().isEmpty()) {
                    throw new NumberFormatException();
                }

                rafaga[i] = Integer.parseInt(valRafaga.toString().trim());
                llegada[i] = Integer.parseInt(valLlegada.toString().trim());

                if (valPrioridad == null || valPrioridad.toString().trim().isEmpty()) {
                    if (requierePrioridad) {
                        throw new NumberFormatException();
                    } else {
                        prioridad[i] = 0;
                    }
                } else {
                    prioridad[i] = Integer.parseInt(valPrioridad.toString().trim());
                }

                if (rafaga[i] <= 0 || llegada[i] < 0 || prioridad[i] < 0) throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            String msg = requierePrioridad ?
                    "Este algoritmo requiere que llenes la columna 'Prioridad' con valores numericos >= 0." :
                    "Datos invalidos o incompletos. Rafaga de CPU debe ser > 0 y T. llegada >= 0.";
            JOptionPane.showMessageDialog(this, msg);
            return false;
        }
        quantum = (int) cbQuantum.getSelectedItem();
        return true;
    }

    boolean leerTablaParaComparar() {
        if (tablaDatos.isEditing()) tablaDatos.getCellEditor().stopCellEditing();
        n = modeloDatos.getRowCount();
        rafaga = new int[n];
        llegada = new int[n];
        prioridad = new int[n];
        try {
            for (int i = 0; i < n; i++) {
                Object valRafaga = modeloDatos.getValueAt(i, 1);
                Object valLlegada = modeloDatos.getValueAt(i, 2);
                Object valPrioridad = modeloDatos.getValueAt(i, 3);

                if (valRafaga == null || valLlegada == null ||
                        valRafaga.toString().trim().isEmpty() ||
                        valLlegada.toString().trim().isEmpty()) {
                    throw new NumberFormatException();
                }

                rafaga[i] = Integer.parseInt(valRafaga.toString().trim());
                llegada[i] = Integer.parseInt(valLlegada.toString().trim());

                if (valPrioridad == null || valPrioridad.toString().trim().isEmpty()) {
                    prioridad[i] = 0;
                } else {
                    prioridad[i] = Integer.parseInt(valPrioridad.toString().trim());
                }

                if (rafaga[i] <= 0 || llegada[i] < 0 || prioridad[i] < 0) throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Datos invalidos o incompletos. Rafaga > 0 y T. llegada >= 0.");
            return false;
        }
        quantum = (int) cbQuantum.getSelectedItem();
        return true;
    }

    void mostrar(int alg) {
        if (!leerTabla(alg)) return;

        LogicaYGantt simulador = new LogicaYGantt(n, quantum, rafaga, llegada, prioridad);
        simulador.ejecutar(alg);
        fin = simulador.getFin();
        gantt = simulador.getGantt();

        Promedios calc = new Promedios(n, fin, llegada, rafaga);

        // PPK: solo los Round Robin muestran el quantum
        lblAlgoritmo.setText("Algoritmo: " + NOMBRES[alg] + (alg == 5 || alg == 6 ? " (quantum " + quantum + ")" : ""));
        StringBuilder texto = new StringBuilder();
        for (int i = 0; i < n; i++) {
            texto.append("Trabajo ").append(letra(i)).append(": finalizacion = ").append(fin[i])
                    .append(", retorno = ").append(calc.retorno(i)).append(", espera = ").append(calc.espera(i)).append("\n");
        }
        // PPK: muestra la bitacora de manos debajo de los resultados
        if (alg == 7) {
            texto.append("\nManos jugadas:\n");
            for (String linea : simulador.getBitacora()) texto.append(linea).append("\n");
        }
        textoResultados.setText(texto.toString());
        lblPromRetorno.setText("Tiempo promedio de retorno: " + String.format("%.2f", calc.promRetorno()));
        lblPromEspera.setText("Tiempo promedio de espera: " + String.format("%.2f", calc.promEspera()));
        cartas.show(areaGantt, "boton");
    }

    void mostrarDiagrama() {
        if (gantt == null) {
            JOptionPane.showMessageDialog(this, "Primero selecciona un algoritmo y presiona 'Ejecutar algoritmo'.");
            return;
        }
        StringBuilder texto = new StringBuilder();
        for (int[] s : gantt) {
            String quien = (s[0] == -1) ? "-" : letra(s[0]);
            texto.append(s[1]).append(" || ").append(quien).append(" || ");
        }
        texto.append(gantt.get(gantt.size() - 1)[2]);
        textoGantt.setText(texto.toString());
        cartas.show(areaGantt, "diagrama");
    }

    void comparar() {
        if (!leerTablaParaComparar()) return;
        int total = NOMBRES.length;
        double[] esp = new double[total];
        double[] ret = new double[total];
        int mejor = 0;
        StringBuilder texto = new StringBuilder(String.format("%-28s %-9s %-9s %-11s %-10s %-11s %-9s%n",
                "Algoritmo", "Espera", "Retorno", "Turnaround", "Esp. max", "Throughput", "% ociosa"));

        for (int i = 0; i < total; i++) {
            LogicaYGantt simulador = new LogicaYGantt(n, quantum, rafaga, llegada, prioridad);
            simulador.ejecutar(i);
            Promedios calc = new Promedios(n, simulador.getFin(), llegada, rafaga);
            // Metricas: turnaround (fin - llegada), espera maxima, throughput y % de CPU ociosa
            Metricas met = new Metricas(simulador.getFin(), llegada, rafaga, simulador.getGantt());

            esp[i] = calc.promEspera();
            ret[i] = calc.promRetorno();
            texto.append(String.format("%-28s %-9.2f %-9.2f %-11.2f %-10d %-11.3f %-9.1f%n",
                    NOMBRES[i], esp[i], ret[i], met.turnaroundPromedio(), met.esperaMaxima(),
                    met.throughput(), met.porcentajeCpuOciosa()));
            if (esp[i] < esp[mejor] || (esp[i] == esp[mejor] && ret[i] < ret[mejor])) mejor = i;
        }

        StringBuilder ganadores = new StringBuilder();
        for (int i = 0; i < total; i++) {
            if (esp[i] == esp[mejor] && ret[i] == ret[mejor]) {
                if (ganadores.length() > 0) ganadores.append(", ");
                ganadores.append(NOMBRES[i]);
            }
        }
        texto.append("\nMas eficiente con los datos actuales: ").append(ganadores);
        texto.append("\nRetorno = fin (como lo calcula el profesor). Turnaround = fin - llegada.");

        JTextArea area = new JTextArea(texto.toString());
        area.setFont(new Font("Monospaced", Font.PLAIN, 13));
        area.setEditable(false);
        JOptionPane.showMessageDialog(this, area, "Comparacion", JOptionPane.PLAIN_MESSAGE);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Ventana().setVisible(true));
    }
}