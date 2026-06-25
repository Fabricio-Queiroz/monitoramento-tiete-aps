import javafx.animation.*;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.collections.*;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.*;
import javafx.scene.shape.*;
import javafx.scene.text.*;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * SERVIDOR GUI v2.0 — PLATAFORMA INTELIGENTE DE MONITORAMENTO AMBIENTAL
 * Rio Tietê — Secretaria de Estado do Meio Ambiente SP
 *
 * Recursos:
 *  - Autenticação + criptografia AES-256
 *  - Banco SQLite para histórico
 *  - Dashboard com 3 gráficos em tempo real
 *  - Mapa estilizado do Rio Tietê com pontos animados
 *  - Notificação por e-mail (demo) em alertas críticos
 *  - Toggle tema claro/escuro
 *  - Animações de alerta (flash de tela)
 */
public class MonitorServerGUI extends Application {

    static final int PORT = 5000;
    static final int MULTICAST_PORT = 6000;
    static final String MULTICAST_GROUP = "230.0.0.1";

    static Map<String, PrintWriter> clientes   = new ConcurrentHashMap<>();
    static Map<String, String>      tokenNomes = new ConcurrentHashMap<>();
    static AtomicInteger totalAlertas = new AtomicInteger(0);
    static AtomicInteger totalRels    = new AtomicInteger(0);

    boolean darkMode = true;
    private BorderPane root;
    private Stage primaryStage;

    private LineChart<String,Number> graficoPH, graficoDBO, graficoTemp;
    private XYChart.Series<String,Number> seriePH, serieDBO, serieTemp;
    private Label lbConectados, lbAlertas, lbRels, lbPhMedia, lbDboMedia;
    private ListView<LogEntry>     logList;
    private ListView<ClienteInfo>  clientesView;
    private ObservableList<LogEntry>    logItems      = FXCollections.observableArrayList();
    private ObservableList<ClienteInfo> clientesItems = FXCollections.observableArrayList();
    private Map<String, Circle> mapaPoints = new HashMap<>();

    private int leituraIdx = 0;
    private double somaph = 0, somadbo = 0;
    private int countPhLeituras = 0, countDboLeituras = 0;

    @Override
    public void start(Stage stage) {
        this.primaryStage = stage;
        DatabaseManager.inicializar();
        EmailAlertService.inicializar();

        stage.setTitle("Monitor Ambiental v2.0 — Servidor Central | Rio Tietê");
        stage.setMinWidth(1100); stage.setMinHeight(700);

        root = new BorderPane();
        root.setStyle(bgStyle());

        root.setTop(criarTopBar());
        root.setLeft(criarSidebar());
        root.setCenter(criarCentro());
        root.setBottom(criarBottomBar());

        stage.setScene(new Scene(root, 1200, 750));
        stage.show();
        iniciarServidor();
        iniciarTimerAtualiza();
    }

    // ── ESTILOS DINÂMICOS ─────────────────────────────────────────────────────
    String bgStyle()  { return "-fx-background-color:" + (darkMode ? "#0f1117" : "#f1f5f9") + ";"; }
    String bg()       { return darkMode ? "#0f1117" : "#f1f5f9"; }
    String bg2()      { return darkMode ? "#1a1d2e" : "#ffffff"; }
    String bg3()      { return darkMode ? "#12141f" : "#e2e8f0"; }
    String bd()       { return darkMode ? "#2a2d40" : "#cbd5e1"; }
    String tx()       { return darkMode ? "#e2e8f0" : "#1e293b"; }
    String tx2()      { return darkMode ? "#94a3b8" : "#64748b"; }

    // ── TOP BAR ───────────────────────────────────────────────────────────────
    HBox criarTopBar() {
        HBox bar = new HBox(14);
        bar.setPadding(new Insets(12,20,12,20));
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setStyle("-fx-background-color:" + bg3() + ";-fx-border-color:" + bd() + ";-fx-border-width:0 0 1 0;");

        Circle dot = new Circle(6, Color.web("#22c55e"));
        pulso(dot);
        lbConectados = lbl("0 inspetores", 12, false, tx2());
        Label titulo  = lbl("MONITOR AMBIENTAL v2.0  —  Rio Tietê | Sec. Meio Ambiente SP", 13, true, "#3b82f6");
        Label seg     = lbl("AES-256  |  TCP/IP  |  Multicast UDP  |  SQLite", 11, false, tx2());
        Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);

        Button btnTema = new Button(darkMode ? "☀ Modo Claro" : "◑ Modo Escuro");
        btnTema.setStyle("-fx-background-color:" + bg2() + ";-fx-text-fill:" + tx2() + ";-fx-border-color:" + bd() + ";-fx-border-radius:5;-fx-background-radius:5;-fx-font-size:11;-fx-padding:5 12;-fx-cursor:hand;");
        btnTema.setOnAction(e -> { darkMode = !darkMode; rebuild(); });

        bar.getChildren().addAll(dot, titulo, sp, lbConectados, vsep(), seg, vsep(), btnTema);
        return bar;
    }

    // ── SIDEBAR ───────────────────────────────────────────────────────────────
    VBox criarSidebar() {
        VBox side = new VBox(12);
        side.setPrefWidth(235); side.setPadding(new Insets(14));
        side.setStyle("-fx-background-color:" + bg3() + ";-fx-border-color:" + bd() + ";-fx-border-width:0 1 0 0;");

        lbAlertas  = lbl("0", 22, true, "#ef4444");
        lbRels     = lbl("0", 22, true, "#3b82f6");
        lbPhMedia  = lbl("—", 22, true, "#22c55e");
        lbDboMedia = lbl("—", 22, true, "#f59e0b");

        GridPane grid = new GridPane(); grid.setHgap(8); grid.setVgap(8);
        grid.add(metCard("Alertas",    lbAlertas),  0, 0);
        grid.add(metCard("Relatórios", lbRels),     1, 0);
        grid.add(metCard("pH médio",   lbPhMedia),  0, 1);
        grid.add(metCard("DBO médio",  lbDboMedia), 1, 1);

        clientesView = new ListView<>(clientesItems);
        clientesView.setPrefHeight(190);
        clientesView.setStyle("-fx-background-color:" + bg2() + ";-fx-border-color:" + bd() + ";-fx-control-inner-background:" + bg2() + ";");
        clientesView.setCellFactory(lv -> new ClienteCell());
        VBox.setVgrow(clientesView, Priority.ALWAYS);

        Pane mapa = criarMapa();

        side.getChildren().addAll(
            lbl("MÉTRICAS", 10, true, tx2()), grid,
            new Separator(),
            lbl("INSPETORES ATIVOS", 10, true, tx2()), clientesView,
            new Separator(),
            lbl("MAPA — RIO TIETÊ", 10, true, tx2()), mapa
        );
        return side;
    }

    Pane criarMapa() {
        Pane p = new Pane();
        p.setPrefSize(207, 120);
        p.setStyle("-fx-background-color:" + bg2() + ";-fx-border-color:" + bd() + ";-fx-border-radius:6;-fx-background-radius:6;");

        CubicCurve rio = new CubicCurve(8,60, 55,25, 140,95, 198,60);
        rio.setStroke(Color.web("#1d4ed8")); rio.setStrokeWidth(2.5); rio.setFill(Color.TRANSPARENT);

        Text tRio = new Text("Rio Tietê"); tRio.setX(75); tRio.setY(15);
        tRio.setFill(Color.web("#3b82f6")); tRio.setFont(Font.font("Arial", FontWeight.BOLD, 9));

        p.getChildren().addAll(rio, tRio);

        String[][] pts = {
            {"salesopolis","Salesópolis","15","58"},
            {"mogi","Mogi Guaçu","68","37"},
            {"sumare","Sumaré","112","52"},
            {"rmsp","RMSP Km 47","162","60"},
        };
        for (String[] pt : pts) {
            Circle c = new Circle(5, Color.web("#374151"));
            c.setCenterX(Double.parseDouble(pt[2]));
            c.setCenterY(Double.parseDouble(pt[3]));
            c.setStroke(Color.web(bd())); c.setStrokeWidth(1);
            Tooltip.install(c, new Tooltip(pt[1]));
            mapaPoints.put(pt[0], c);
            Text t = new Text(pt[1]); t.setFont(Font.font(7)); t.setFill(Color.web(tx2()));
            t.setX(Double.parseDouble(pt[2]) - 20);
            t.setY(Double.parseDouble(pt[3]) + 14);
            p.getChildren().addAll(c, t);
        }
        return p;
    }

    // ── CENTRO ────────────────────────────────────────────────────────────────
    SplitPane criarCentro() {
        SplitPane sp = new SplitPane();
        sp.setDividerPositions(0.62);
        sp.setStyle("-fx-background-color:" + bg() + ";");
        sp.getItems().addAll(criarDashboard(), criarLog());
        return sp;
    }

    VBox criarDashboard() {
        VBox box = new VBox(10); box.setPadding(new Insets(14));
        box.setStyle("-fx-background-color:" + bg() + ";");

        seriePH   = new XYChart.Series<>(); seriePH.setName("pH");
        serieDBO  = new XYChart.Series<>(); serieDBO.setName("DBO");
        serieTemp = new XYChart.Series<>(); serieTemp.setName("Temp");

        graficoPH   = mkGrafico("pH  (×10)", "#22c55e", seriePH);
        graficoDBO  = mkGrafico("DBO  mg/L", "#f59e0b", serieDBO);
        graficoTemp = mkGrafico("Temperatura  °C", "#3b82f6", serieTemp);

        HBox graficos = new HBox(10);
        graficos.getChildren().addAll(graficoPH, graficoDBO, graficoTemp);
        HBox.setHgrow(graficoPH,   Priority.ALWAYS);
        HBox.setHgrow(graficoDBO,  Priority.ALWAYS);
        HBox.setHgrow(graficoTemp, Priority.ALWAYS);
        VBox.setVgrow(graficos, Priority.ALWAYS);

        box.getChildren().addAll(lbl("DASHBOARD  —  INDICADORES EM TEMPO REAL", 11, true, tx2()), graficos);
        return box;
    }

    LineChart<String,Number> mkGrafico(String nome, String cor, XYChart.Series<String,Number> serie) {
        CategoryAxis x = new CategoryAxis();
        NumberAxis   y = new NumberAxis();
        x.setStyle("-fx-tick-label-fill:" + tx2() + ";");
        y.setStyle("-fx-tick-label-fill:" + tx2() + ";");
        LineChart<String,Number> chart = new LineChart<>(x, y);
        chart.setTitle(nome);
        chart.setAnimated(false);
        chart.setLegendVisible(false);
        chart.setStyle("-fx-background-color:" + bg2() + ";-fx-plot-background-color:" + bg2() + ";");
        chart.getData().add(serie);
        return chart;
    }

    VBox criarLog() {
        VBox box = new VBox(8); box.setPadding(new Insets(14));
        box.setStyle("-fx-background-color:" + bg() + ";");

        logList = new ListView<>(logItems);
        logList.setStyle("-fx-background-color:#0a0d14;-fx-border-color:" + bd() + ";-fx-control-inner-background:#0a0d14;");
        logList.setCellFactory(lv -> new LogCell());
        VBox.setVgrow(logList, Priority.ALWAYS);

        box.getChildren().addAll(lbl("LOG DE COMUNICAÇÕES", 11, true, tx2()), logList);
        return box;
    }

    // ── BOTTOM ────────────────────────────────────────────────────────────────
    HBox criarBottomBar() {
        HBox bar = new HBox(10); bar.setPadding(new Insets(10,18,10,18)); bar.setAlignment(Pos.CENTER_LEFT);
        bar.setStyle("-fx-background-color:" + bg3() + ";-fx-border-color:" + bd() + ";-fx-border-width:1 0 0 0;");

        TextField f = new TextField();
        f.setPromptText("ALERTA <msg>  |  LISTAR  |  EXPORTAR  |  mensagem broadcast...");
        f.setStyle("-fx-background-color:" + bg2() + ";-fx-text-fill:" + tx() + ";-fx-border-color:" + bd() + ";-fx-prompt-text-fill:" + tx2() + ";-fx-padding:7;");
        HBox.setHgrow(f, Priority.ALWAYS);

        Button bEnv = btn2("Broadcast",    "#1d4ed8", e -> { processarCmd(f.getText()); f.clear(); });
        Button bAlt = btn2("Alerta Geral", "#dc2626", e -> dialogAlerta());
        Button bExp = btn2("Exportar CSV", "#0f766e", e -> exportarCSV());
        Button bLmp = btn2("Limpar Log",   "#374151", e -> logItems.clear());

        f.setOnAction(e -> bEnv.fire());
        bar.getChildren().addAll(f, bEnv, bAlt, bExp, bLmp);
        return bar;
    }

    // ── REDE ──────────────────────────────────────────────────────────────────
    void iniciarServidor() {
        addLog("SISTEMA", "Servidor TCP v2.0 — porta " + PORT, "SYS");
        addLog("SISTEMA", "Criptografia AES-256-CBC ativa", "SYS");
        addLog("SISTEMA", "Aguardando autenticações...", "SYS");
        new Thread(() -> {
            try {
                ServerSocket ss = new ServerSocket(PORT);
                while (true) new Thread(new TratadorV2(ss.accept(), this)).start();
            } catch (IOException e) { addLog("SISTEMA", "Erro servidor: " + e.getMessage(), "ERR"); }
        }, "srv").start();
    }

    synchronized void broadcast(String msg, String excluir) {
        String fmt = "[" + new SimpleDateFormat("HH:mm:ss").format(new Date()) + "] " + msg;
        String enc = SecurityManager.wrapEncrypted(fmt);
        clientes.forEach((n, o) -> { if (!n.equals(excluir)) o.println(enc); });
        DatabaseManager.salvarMensagem("SERVIDOR", "BROADCAST", msg);
    }

    void multicast(String alerta) {
        try {
            InetAddress g = InetAddress.getByName(MULTICAST_GROUP);
            DatagramSocket s = new DatagramSocket();
            byte[] d = alerta.getBytes();
            s.send(new DatagramPacket(d, d.length, g, MULTICAST_PORT)); s.close();
            addLog("MULTICAST", "→ " + MULTICAST_GROUP + "  |  " + alerta, "WARN");
        } catch (IOException e) { addLog("ERRO", e.getMessage(), "ERR"); }
    }

    void onClienteConectado(String nome, String token, PrintWriter out, String ip) {
        clientes.put(nome, out); tokenNomes.put(token, nome);
        DatabaseManager.registrarLogin(nome, ip);
        Platform.runLater(() -> {
            clientesItems.add(new ClienteInfo(nome, ip));
            lbConectados.setText(clientes.size() + " inspetor(es)");
            mapaPoints.entrySet().stream()
                .filter(e -> nome.toLowerCase().contains(e.getKey()))
                .forEach(e -> { e.getValue().setFill(Color.web("#22c55e")); pulso(e.getValue()); });
        });
        addLog("CONEXÃO", "[+] " + nome + "  |  " + ip, "INFO");
        broadcast(">> " + nome + " entrou no sistema.", nome);
    }

    void onClienteDesconectado(String nome, String token) {
        clientes.remove(nome); tokenNomes.remove(token);
        DatabaseManager.registrarLogout(nome);
        SecurityManager.encerrarSessao(token);
        Platform.runLater(() -> {
            clientesItems.removeIf(c -> c.getNome().equals(nome));
            lbConectados.setText(clientes.size() + " inspetor(es)");
        });
        addLog("CONEXÃO", "[-] " + nome + " desconectado", "WARN");
        broadcast(">> " + nome + " saiu.", null);
    }

    void onRelatorio(String inspetor, String dados) {
        totalRels.incrementAndGet();
        Platform.runLater(() -> lbRels.setText(String.valueOf(totalRels.get())));
        double ph   = parseVal(dados, "pH");
        double dbo  = parseVal(dados, "DBO");
        double temp = parseVal(dados, "Temp");
        DatabaseManager.salvarLeitura(inspetor, "campo", ph, dbo, temp, dados);
        if (ph > 0) {
            somaph += ph;
            countPhLeituras++;
        }
        if (dbo > 0) {
            somadbo += dbo;
            countDboLeituras++;
        }
        leituraIdx++;
        String lbl = "#" + leituraIdx;
        Platform.runLater(() -> {
            if (ph > 0) {
                seriePH.getData().add(new XYChart.Data<>(lbl, ph * 10));
                if (seriePH.getData().size() > 15) seriePH.getData().remove(0);
                lbPhMedia.setText(String.format("%.1f", somaph / countPhLeituras));
            }
            if (dbo > 0) {
                serieDBO.getData().add(new XYChart.Data<>(lbl, dbo));
                if (serieDBO.getData().size() > 15) serieDBO.getData().remove(0);
                lbDboMedia.setText(String.format("%.0f", somadbo / countDboLeituras));
            }
            if (temp > 0) {
                serieTemp.getData().add(new XYChart.Data<>(lbl, temp));
                if (serieTemp.getData().size() > 15) serieTemp.getData().remove(0);
            }
        });
        addLog("RELATÓRIO", "[" + inspetor + "]  " + dados, "INFO");
    }

    void onAlerta(String origem, String msg) {
        int id = DatabaseManager.salvarAlerta(origem, msg, "CAMPO");
        totalAlertas.incrementAndGet();
        Platform.runLater(() -> {
            lbAlertas.setText(String.valueOf(totalAlertas.get()));
            FadeTransition ft = new FadeTransition(Duration.millis(200), root);
            ft.setFromValue(1.0); ft.setToValue(0.7);
            ft.setCycleCount(6); ft.setAutoReverse(true); ft.play();
            mapaPoints.values().forEach(c -> c.setFill(Color.web("#ef4444")));
            PauseTransition pause = new PauseTransition(Duration.seconds(2));
            pause.setOnFinished(e -> mapaPoints.values().forEach(c -> c.setFill(Color.web("#374151"))));
            pause.play();
        });
        boolean ok = EmailAlertService.enviarAlertaDemo(origem, msg);
        if (ok && id > 0) DatabaseManager.marcarAlertaEmailEnviado(id);
        addLog("ALERTA", "[" + origem + "]  " + msg + "  |  e-mail: " + (ok ? "✓ enviado" : "✗ falhou"), "ALERT");
    }

    void addLog(String cat, String msg, String tipo) {
        String ts = new SimpleDateFormat("HH:mm:ss").format(new Date());
        Platform.runLater(() -> {
            logItems.add(new LogEntry(ts, cat, msg, tipo));
            if (logItems.size() > 600) logItems.remove(0);
            logList.scrollTo(logItems.size() - 1);
        });
    }

    void processarCmd(String cmd) {
        if (cmd == null || cmd.isBlank()) return;
        if (cmd.toUpperCase().startsWith("ALERTA ")) {
            String m = cmd.substring(7);
            broadcast("[ALERTA DO SERVIDOR] " + m, null);
            multicast("[ALERTA] " + m);
            onAlerta("SERVIDOR", m);
        } else if (cmd.equalsIgnoreCase("LISTAR")) {
            addLog("SISTEMA", "Clientes: " + clientes.keySet(), "SYS");
        } else if (cmd.equalsIgnoreCase("EXPORTAR")) {
            exportarCSV();
        } else {
            broadcast("[SERVIDOR] " + cmd, null);
            addLog("CHAT", cmd, "INFO");
        }
    }

    void dialogAlerta() {
        TextInputDialog d = new TextInputDialog("Nível crítico de DBO detectado!");
        d.setTitle("Alerta Geral");
        d.setHeaderText("Mensagem para todas equipes + multicast UDP + e-mail:");
        d.showAndWait().ifPresent(m -> { broadcast("[ALERTA] " + m, null); multicast(m); onAlerta("SERVIDOR", m); });
    }

    void exportarCSV() {
        String csv = DatabaseManager.exportarCSV();
        try (PrintWriter pw = new PrintWriter("relatorio_tietê.csv")) { pw.print(csv); }
        catch (Exception e) { addLog("ERRO", e.getMessage(), "ERR"); return; }
        EmailAlertService.enviarRelatorioCSV(csv);
        addLog("SISTEMA", "CSV exportado: relatorio_tietê.csv", "SYS");
    }

    void iniciarTimerAtualiza() {
        Timeline timer = new Timeline(new KeyFrame(Duration.seconds(30), e ->
            Platform.runLater(() -> lbAlertas.setText(String.valueOf(DatabaseManager.totalAlertasHoje())))));
        timer.setCycleCount(javafx.animation.Animation.INDEFINITE);
        timer.play();
    }

    void rebuild() {
        root.setStyle(bgStyle());
        root.setTop(criarTopBar());
        root.setLeft(criarSidebar());
        root.setCenter(criarCentro());
        root.setBottom(criarBottomBar());
        // Repopular dados
        clientesItems.forEach(c -> {});
    }

    // ── HELPERS ───────────────────────────────────────────────────────────────
    static double parseVal(String dados, String campo) {
        try {
            if (!dados.contains(campo + ":")) return 0;
            return Double.parseDouble(dados.split(campo + ":")[1].split("[,\\s]")[0].trim().replaceAll("[^\\d.]",""));
        } catch (Exception e) { return 0; }
    }

    Label lbl(String t, int s, boolean bold, String cor) {
        Label l = new Label(t);
        l.setFont(Font.font("Arial", bold ? FontWeight.BOLD : FontWeight.NORMAL, s));
        l.setTextFill(Color.web(cor)); return l;
    }

    VBox metCard(String lbl, Label val) {
        VBox c = new VBox(2); c.setPadding(new Insets(8,10,8,10));
        c.setStyle("-fx-background-color:" + bg2() + ";-fx-border-color:" + bd() + ";-fx-border-radius:6;-fx-background-radius:6;");
        Label l = new Label(lbl); l.setFont(Font.font("Arial",9)); l.setTextFill(Color.web(tx2()));
        c.getChildren().addAll(l, val); return c;
    }

    Button btn2(String t, String cor, javafx.event.EventHandler<javafx.event.ActionEvent> h) {
        Button b = new Button(t);
        b.setStyle("-fx-background-color:" + cor + ";-fx-text-fill:white;-fx-font-weight:bold;-fx-font-size:11;-fx-background-radius:5;-fx-padding:7 12;-fx-cursor:hand;");
        b.setOnAction(h); return b;
    }

    Separator vsep() { return new Separator(Orientation.VERTICAL); }

    void pulso(Shape s) {
        ScaleTransition st = new ScaleTransition(Duration.millis(900), s);
        st.setFromX(1.0); st.setToX(1.4); st.setFromY(1.0); st.setToY(1.4);
        st.setCycleCount(ScaleTransition.INDEFINITE); st.setAutoReverse(true); st.play();
    }

    @Override public void stop() { DatabaseManager.fechar(); }
    public static void main(String[] args) { launch(args); }

    // ── INNER ─────────────────────────────────────────────────────────────────
    public static class LogEntry {
        final String ts, cat, msg, tipo;
        LogEntry(String ts, String cat, String msg, String tipo) { this.ts=ts; this.cat=cat; this.msg=msg; this.tipo=tipo; }
    }
    public static class ClienteInfo {
        private final String nome, ip;
        ClienteInfo(String nome, String ip) { this.nome=nome; this.ip=ip; }
        public String getNome() { return nome; }
        public String getIp()   { return ip; }
    }

    class LogCell extends ListCell<LogEntry> {
        @Override protected void updateItem(LogEntry item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) { setGraphic(null); setStyle("-fx-background-color:#0a0d14;"); return; }
            HBox row = new HBox(8); row.setAlignment(Pos.CENTER_LEFT);
            String cor = switch (item.tipo) {
                case "ERR"   -> "#ef4444"; case "WARN"  -> "#f59e0b";
                case "ALERT" -> "#f87171"; case "INFO"  -> "#60a5fa";
                default      -> "#22c55e";
            };
            row.getChildren().addAll(mk("["+item.ts+"]","#2d6a4f",false), mk("["+item.cat+"]",cor,true), mk(item.msg,"#c9d1d9",false));
            setGraphic(row); setStyle("-fx-background-color:#0a0d14;-fx-padding:3 8;");
        }
        Label mk(String t, String c, boolean b) {
            Label l = new Label(t); l.setFont(Font.font("Courier New", b?FontWeight.BOLD:FontWeight.NORMAL,11)); l.setTextFill(Color.web(c)); return l;
        }
    }

    class ClienteCell extends ListCell<ClienteInfo> {
        @Override protected void updateItem(ClienteInfo item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) { setGraphic(null); setStyle("-fx-background-color:"+bg2()+";"); return; }
            HBox row = new HBox(8); row.setAlignment(Pos.CENTER_LEFT);
            Circle d = new Circle(5, Color.web("#22c55e"));
            Label n = new Label(item.getNome()); n.setFont(Font.font("Arial",FontWeight.BOLD,12)); n.setTextFill(Color.web(tx()));
            Label ip = new Label(item.getIp()); ip.setFont(Font.font("Arial",10)); ip.setTextFill(Color.web(tx2()));
            Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
            row.getChildren().addAll(d, n, sp, ip);
            setGraphic(row); setStyle("-fx-background-color:"+bg2()+";-fx-padding:5 8;");
        }
    }
}

class TratadorV2 implements Runnable {
    private final Socket socket;
    private final MonitorServerGUI srv;
    private String nome, token;
    private PrintWriter out;

    TratadorV2(Socket s, MonitorServerGUI srv) { this.socket=s; this.srv=srv; }

    @Override public void run() {
        try {
            out = new PrintWriter(socket.getOutputStream(), true);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            out.println("AUTH_REQUEST");
            String authLine = in.readLine();
            if (authLine == null || !authLine.startsWith(SecurityManager.CMD_AUTH)) {
                out.println(SecurityManager.CMD_FAIL); socket.close(); return;
            }
            String[] parts = authLine.substring(5).split(":", 2);
            if (parts.length < 2) { out.println(SecurityManager.CMD_FAIL); socket.close(); return; }
            boolean usuarioJaConectado = MonitorServerGUI.clientes.keySet().stream()
                .anyMatch(cliente -> cliente.equalsIgnoreCase(parts[0]));
            if (usuarioJaConectado) {
                out.println(SecurityManager.CMD_FAIL);
                srv.addLog("AUTH", "Usuário já conectado: " + parts[0], "WARN");
                socket.close();
                return;
            }
            token = SecurityManager.autenticar(parts[0], parts[1]);
            if (token == null) {
                out.println(SecurityManager.CMD_FAIL);
                srv.addLog("AUTH", "Falha: " + parts[0] + " de " + socket.getInetAddress().getHostAddress(), "ERR");
                socket.close(); return;
            }
            nome = parts[0];
            out.println(SecurityManager.CMD_OK + token);
            srv.onClienteConectado(nome, token, out, socket.getInetAddress().getHostAddress());
            String linha;
            while ((linha = in.readLine()) != null) {
                String msg = SecurityManager.unwrapDecryptStrict(linha);
                if (msg == null) {
                    out.println(SecurityManager.wrapEncrypted("SERVIDOR: Mensagem rejeitada. Use o canal criptografado."));
                    continue;
                }
                processar(msg);
            }
        } catch (IOException ignored) {
        } finally {
            if (nome != null) srv.onClienteDesconectado(nome, token != null ? token : "");
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    void processar(String msg) {
        if (msg.startsWith("/relatorio ")) {
            srv.onRelatorio(nome, msg.substring(11));
            srv.broadcast("[REL - " + nome + "] " + msg.substring(11), null);
        } else if (msg.startsWith("/alerta ")) {
            String a = msg.substring(8);
            srv.onAlerta(nome, a);
            srv.broadcast("[ALERTA de " + nome + "] " + a, null);
            srv.multicast("[ALERTA de " + nome + "] " + a);
        } else if (msg.equalsIgnoreCase("/status")) {
            out.println(SecurityManager.wrapEncrypted("SERVIDOR: Ativos: " + MonitorServerGUI.clientes.keySet()));
        } else {
            srv.broadcast("[" + nome + "]: " + msg, nome);
            srv.addLog("CHAT", "[" + nome + "]: " + msg, "INFO");
        }
    }
}
