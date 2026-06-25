import javafx.animation.*;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.*;
import javafx.scene.shape.*;
import javafx.scene.text.*;
import javafx.stage.*;
import javafx.util.Duration;

import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * CLIENTE GUI v2.0 — INSPETOR DE CAMPO
 * Recursos:
 *  - Tela de login com autenticação AES-256
 *  - Dashboard com gráficos próprios das leituras
 *  - Mapa de posição do inspetor no Rio Tietê
 *  - Tema claro/escuro
 *  - Recepção de alertas multicast com animação
 *  - Formulário de relatório completo (pH, DBO, Temperatura)
 *  - Envio de arquivos via FileServer
 */
public class MonitorClientGUI extends Application {

    private static final int PORT = 5000;
    private static final int FILE_PORT = 5001;
    private static final int MULTICAST_PORT = 6000;
    private static final String MULTICAST_GROUP = "230.0.0.1";

    private Socket socket;
    private PrintWriter out;
    private MulticastSocket multicastSocket;
    private Thread multicastThread;
    private String nomeInspetor = "", host = "localhost", localInspetor = "";
    private boolean darkMode = true;
    private boolean conectado = false;
    private Stage stage;
    private BorderPane root;

    // UI
    private TextArea chatArea;
    private Label lbStatus, lbLocal, lbHost;
    private Circle statusDot;
    private StackPane mainStack;
    private VBox loginPane, appPane;

    // Gráfico próprio do cliente
    private LineChart<String,Number> graficoCli;
    private XYChart.Series<String,Number> seriePHCli, serieDBOCli;
    private int leituraIdxCli = 0;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        stage.setTitle("Monitor Ambiental v2.0 — Inspetor de Campo");
        stage.setMinWidth(780); stage.setMinHeight(600);

        root = new BorderPane();
        root.setStyle(bg0());

        mainStack = new StackPane();
        loginPane = criarLogin();
        appPane   = criarApp();
        appPane.setVisible(false);
        mainStack.getChildren().addAll(appPane, loginPane);

        root.setTop(criarTopBar());
        root.setCenter(mainStack);
        root.setBottom(criarBottomBar());

        stage.setScene(new Scene(root, 860, 640));
        stage.show();
    }

    // ── ESTILOS ───────────────────────────────────────────────────────────────
    String bg0() { return "-fx-background-color:" + (darkMode?"#0f1117":"#f1f5f9") + ";"; }
    String bg()  { return darkMode?"#0f1117":"#f1f5f9"; }
    String bg2() { return darkMode?"#1a1d2e":"#ffffff"; }
    String bg3() { return darkMode?"#12141f":"#e2e8f0"; }
    String bd()  { return darkMode?"#2a2d40":"#cbd5e1"; }
    String tx()  { return darkMode?"#e2e8f0":"#1e293b"; }
    String tx2() { return darkMode?"#94a3b8":"#64748b"; }

    // ── TOP BAR ───────────────────────────────────────────────────────────────
    HBox criarTopBar() {
        HBox bar = new HBox(12); bar.setPadding(new Insets(11,18,11,18)); bar.setAlignment(Pos.CENTER_LEFT);
        bar.setStyle("-fx-background-color:"+bg3()+";-fx-border-color:"+bd()+";-fx-border-width:0 0 1 0;");

        statusDot = new Circle(6, Color.web("#ef4444"));
        lbStatus  = lbl("DESCONECTADO", 12, true, "#ef4444");
        lbHost    = lbl("", 11, false, tx2());
        lbLocal   = lbl("", 11, false, tx2());
        Label titulo = lbl("INSPETOR DE CAMPO  —  Rio Tietê", 13, true, "#3b82f6");
        Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);

        Button btnTema = new Button(darkMode?"☀ Claro":"◑ Escuro");
        btnTema.setStyle("-fx-background-color:"+bg2()+";-fx-text-fill:"+tx2()+";-fx-border-color:"+bd()+";-fx-border-radius:5;-fx-background-radius:5;-fx-font-size:11;-fx-padding:5 12;-fx-cursor:hand;");
        btnTema.setOnAction(e -> { darkMode=!darkMode; btnTema.setText(darkMode?"☀ Claro":"◑ Escuro"); rebuild(); });

        bar.getChildren().addAll(statusDot, lbStatus, vsep(), lbHost, vsep(), lbLocal, sp, titulo, vsep(), btnTema);
        return bar;
    }

    // ── LOGIN ─────────────────────────────────────────────────────────────────
    VBox criarLogin() {
        VBox box = new VBox(); box.setAlignment(Pos.CENTER); box.setStyle("-fx-background-color:"+bg()+";");

        VBox card = new VBox(12); card.setMaxWidth(370);
        card.setPadding(new Insets(28,32,28,32));
        card.setStyle("-fx-background-color:"+bg2()+";-fx-border-color:"+bd()+";-fx-border-radius:10;-fx-background-radius:10;");

        Label t  = lbl("Entrar no Sistema", 17, true, tx());
        Label st = lbl("Plataforma de Monitoramento Ambiental — Rio Tietê", 11, false, tx2());

        // Separador azul no topo
        Rectangle accent = new Rectangle(310, 3, Color.web("#3b82f6"));
        accent.setArcWidth(3); accent.setArcHeight(3);

        TextField fUsuario = input("Usuário (ex: inspetor1)");
        PasswordField fSenha = new PasswordField(); fSenha.setPromptText("Senha");
        fSenha.setStyle("-fx-background-color:"+bg3()+";-fx-text-fill:"+tx()+";-fx-border-color:"+bd()+";-fx-prompt-text-fill:"+tx2()+";-fx-padding:8;-fx-border-radius:5;-fx-background-radius:5;");
        TextField fHost    = input("IP do servidor (ex: 192.168.1.10)");
        TextField fLocal   = input("Local de inspeção (ex: Indústria Km 47)");

        fHost.setText("localhost");

        Label lbErr = lbl("", 11, false, "#ef4444");

        Button btnConectar = new Button("Conectar");
        btnConectar.setMaxWidth(Double.MAX_VALUE);
        btnConectar.setStyle("-fx-background-color:#1d4ed8;-fx-text-fill:white;-fx-font-weight:bold;-fx-font-size:13;-fx-background-radius:6;-fx-padding:10;-fx-cursor:hand;");

        // Credenciais demo
        Label hint = lbl("Use as credenciais definidas no seu security.properties local.", 10, false, tx2());
        hint.setWrapText(true);

        btnConectar.setOnAction(e -> {
            String u = fUsuario.getText().trim();
            String s = fSenha.getText();
            String h = fHost.getText().trim();
            String lc = fLocal.getText().trim();
            if (u.isEmpty() || s.isEmpty()) { lbErr.setText("Informe usuário e senha."); return; }
            nomeInspetor = u; host = h.isEmpty() ? "localhost" : h; localInspetor = lc;
            lbErr.setText("Autenticando via AES-256...");
            btnConectar.setDisable(true);
            conectar(u, s, lbErr, btnConectar);
        });
        fSenha.setOnAction(e -> btnConectar.fire());

        card.getChildren().addAll(accent, t, st, new Separator(),
            rotulo("Usuário"), fUsuario, rotulo("Senha"), fSenha,
            rotulo("IP do Servidor"), fHost, rotulo("Local de Inspeção"), fLocal,
            btnConectar, lbErr, hint);
        box.getChildren().add(card);
        return box;
    }

    // ── APP PRINCIPAL ─────────────────────────────────────────────────────────
    VBox criarApp() {
        VBox box = new VBox(0); box.setStyle("-fx-background-color:"+bg()+";");

        // Barra de ações
        HBox acoes = new HBox(8); acoes.setPadding(new Insets(10,14,10,14)); acoes.setAlignment(Pos.CENTER_LEFT);
        acoes.setStyle("-fx-background-color:"+bg3()+";-fx-border-color:"+bd()+";-fx-border-width:0 0 1 0;");

        Button bRel  = aBtn("Enviar Relatório", "#0f766e");
        Button bAlt  = aBtn("Disparar Alerta",  "#dc2626");
        Button bArq  = aBtn("Enviar Arquivo",   "#7c3aed");
        Button bSts  = aBtn("Status",           "#1d4ed8");
        Button bDes  = aBtn("Desconectar",      "#374151");

        bRel.setOnAction(e -> dialogRelatorio());
        bAlt.setOnAction(e -> dialogAlerta());
        bArq.setOnAction(e -> dialogArquivo());
        bSts.setOnAction(e -> send("/status"));
        bDes.setOnAction(e -> desconectar());

        acoes.getChildren().addAll(lbl("Ações:", 11, true, tx2()), bRel, bAlt, bArq, bSts, new Region(){{HBox.setHgrow(this,Priority.ALWAYS);}}, bDes);

        // SplitPane: chat + gráfico
        SplitPane split = new SplitPane();
        split.setDividerPositions(0.55);
        split.setStyle("-fx-background-color:"+bg()+";");

        chatArea = new TextArea();
        chatArea.setEditable(false); chatArea.setWrapText(true);
        chatArea.setFont(Font.font("Courier New", 12));
        chatArea.setStyle("-fx-background-color:#0a0d14;-fx-control-inner-background:#0a0d14;-fx-text-fill:#c9d1d9;-fx-border-color:transparent;");
        VBox chatBox = new VBox(8); chatBox.setPadding(new Insets(12)); chatBox.setStyle("-fx-background-color:"+bg()+";");
        chatBox.getChildren().addAll(lbl("COMUNICAÇÕES", 11, true, tx2()), chatArea);
        VBox.setVgrow(chatArea, Priority.ALWAYS);

        // Gráfico do cliente
        seriePHCli  = new XYChart.Series<>(); seriePHCli.setName("pH×10");
        serieDBOCli = new XYChart.Series<>(); serieDBOCli.setName("DBO");
        CategoryAxis x = new CategoryAxis(); NumberAxis y = new NumberAxis();
        x.setStyle("-fx-tick-label-fill:"+tx2()+";"); y.setStyle("-fx-tick-label-fill:"+tx2()+";");
        graficoCli = new LineChart<>(x, y);
        graficoCli.setTitle("Minhas Leituras"); graficoCli.setAnimated(false);
        graficoCli.setStyle("-fx-background-color:"+bg2()+";-fx-plot-background-color:"+bg2()+";");
        graficoCli.getData().add(seriePHCli);
        graficoCli.getData().add(serieDBOCli);
        VBox.setVgrow(graficoCli, Priority.ALWAYS);

        // Mapa posição do inspetor
        Pane miniMapa = criarMiniMapa();
        VBox dirBox = new VBox(10); dirBox.setPadding(new Insets(12)); dirBox.setStyle("-fx-background-color:"+bg()+";");
        dirBox.getChildren().addAll(lbl("MINHAS LEITURAS", 11, true, tx2()), graficoCli, lbl("MINHA POSIÇÃO", 11, true, tx2()), miniMapa);
        VBox.setVgrow(graficoCli, Priority.ALWAYS);

        split.getItems().addAll(chatBox, dirBox);
        VBox.setVgrow(split, Priority.ALWAYS);

        box.getChildren().addAll(acoes, split);
        return box;
    }

    Pane criarMiniMapa() {
        Pane p = new Pane(); p.setPrefSize(Double.MAX_VALUE, 110);
        p.setStyle("-fx-background-color:"+bg2()+";-fx-border-color:"+bd()+";-fx-border-radius:6;-fx-background-radius:6;");
        CubicCurve rio = new CubicCurve(10,55, 80,20, 200,90, 350,55);
        rio.setStroke(Color.web("#1d4ed8")); rio.setStrokeWidth(2.5); rio.setFill(Color.TRANSPARENT);
        Text tRio = new Text("Rio Tietê"); tRio.setX(150); tRio.setY(14);
        tRio.setFill(Color.web("#3b82f6")); tRio.setFont(Font.font("Arial",FontWeight.BOLD,10));

        String[][] pts = {{"15","52","Salesópolis"},{"90","32","Mogi Guaçu"},{"175","48","Sumaré"},{"280","56","RMSP Km 47"}};
        for (String[] pt : pts) {
            Circle c = new Circle(5, Color.web("#374151")); c.setCenterX(Double.parseDouble(pt[0])); c.setCenterY(Double.parseDouble(pt[1]));
            c.setStroke(Color.web(bd())); c.setStrokeWidth(1);
            Text t = new Text(pt[2]); t.setFont(Font.font(8)); t.setFill(Color.web(tx2()));
            t.setX(Double.parseDouble(pt[0])-22); t.setY(Double.parseDouble(pt[1])+15);
            p.getChildren().addAll(c, t);
        }

        // Marcador do inspetor
        Circle meu = new Circle(7, Color.web("#f59e0b"));
        meu.setCenterX(90); meu.setCenterY(32);
        meu.setStroke(Color.web("#fcd34d")); meu.setStrokeWidth(2);
        ScaleTransition st = new ScaleTransition(Duration.millis(900), meu);
        st.setFromX(1.0); st.setToX(1.5); st.setFromY(1.0); st.setToY(1.5);
        st.setCycleCount(ScaleTransition.INDEFINITE); st.setAutoReverse(true); st.play();

        p.getChildren().addAll(rio, tRio, meu);
        return p;
    }

    // ── BOTTOM BAR ────────────────────────────────────────────────────────────
    HBox criarBottomBar() {
        HBox bar = new HBox(10); bar.setPadding(new Insets(10,16,10,16)); bar.setAlignment(Pos.CENTER_LEFT);
        bar.setStyle("-fx-background-color:"+bg3()+";-fx-border-color:"+bd()+";-fx-border-width:1 0 0 0;");
        TextField f = new TextField(); f.setPromptText("Mensagem geral para todas as equipes...");
        f.setStyle("-fx-background-color:"+bg2()+";-fx-text-fill:"+tx()+";-fx-border-color:"+bd()+";-fx-prompt-text-fill:"+tx2()+";-fx-padding:7;");
        HBox.setHgrow(f, Priority.ALWAYS);
        Button b = btn3("Enviar","#1d4ed8",e->{ if(!f.getText().isBlank()){send(f.getText());f.clear();} });
        f.setOnAction(e->b.fire());
        bar.getChildren().addAll(f, b);
        return bar;
    }

    // ── CONEXÃO ───────────────────────────────────────────────────────────────
    void conectar(String usuario, String senha, Label lbErr, Button btnConectar) {
        new Thread(() -> {
            try {
                socket = new Socket(host, PORT);
                out    = new PrintWriter(socket.getOutputStream(), true);
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));

                String prompt = in.readLine(); // "AUTH_REQUEST"
                if (!"AUTH_REQUEST".equals(prompt)) throw new IOException("Protocolo inesperado.");

                // Enviar credenciais
                out.println(SecurityManager.CMD_AUTH + usuario + ":" + senha);
                String resp = in.readLine();

                if (resp == null || resp.equals(SecurityManager.CMD_FAIL)) {
                    Platform.runLater(() -> { lbErr.setText("Falha de autenticação ou usuário já conectado."); btnConectar.setDisable(false); });
                    socket.close(); return;
                }

                // AUTH_OK:<token>
                String token = resp.substring(SecurityManager.CMD_OK.length());
                conectado = true;
                Platform.runLater(() -> {
                    lbStatus.setText("CONECTADO");   lbStatus.setTextFill(Color.web("#22c55e"));
                    statusDot.setFill(Color.web("#22c55e"));
                    lbHost.setText(host + ":" + PORT);
                    lbLocal.setText("Local: " + (localInspetor.isEmpty() ? "campo" : localInspetor));
                    stage.setTitle("Monitor v2.0 — " + usuario + " | " + localInspetor);
                    loginPane.setVisible(false); appPane.setVisible(true);
                });
                appendChat("[Sistema] Autenticado como: " + usuario + " (token: " + token.substring(0,8) + "...)");
                appendChat("[Sistema] Canal criptografado AES-256 estabelecido.");

                iniciarEscutaMulticast();

                // Receber mensagens
                String linha;
                while ((linha = in.readLine()) != null) {
                    String msg = SecurityManager.unwrapDecrypt(linha);
                    appendChat(msg);
                    if (msg.contains("ALERTA")) flashAlerta();
                }
                fecharMulticast();
                conectado = false;
                Platform.runLater(this::mostrarTelaLogin);
            } catch (ConnectException e) {
                Platform.runLater(() -> { lbErr.setText("Servidor não encontrado em " + host + ":" + PORT); btnConectar.setDisable(false); });
            } catch (IOException e) {
                fecharMulticast();
                appendChat("[Sistema] Conexão encerrada: " + e.getMessage());
                conectado = false;
                Platform.runLater(this::mostrarTelaLogin);
            }
        }).start();
    }

    void escutarMulticast() {
        try (MulticastSocket ms = new MulticastSocket(MULTICAST_PORT)) {
            multicastSocket = ms;
            InetAddress grupo = InetAddress.getByName(MULTICAST_GROUP);
            // joinGroup(SocketAddress, NetworkInterface) — API não depreciada no Java 17+
            ms.joinGroup(new InetSocketAddress(grupo, MULTICAST_PORT), null);
            appendChat("[Multicast] Escutando alertas em " + MULTICAST_GROUP + ":" + MULTICAST_PORT);
            byte[] buf = new byte[1024];
            while (conectado && !Thread.currentThread().isInterrupted()) {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                ms.receive(p);
                String alerta = new String(p.getData(), 0, p.getLength());
                appendChat("\n*** ALERTA MULTICAST: " + alerta + " ***\n");
                flashAlerta();
            }
        } catch (IOException e) {
            appendChat("[Multicast] Encerrado.");
        } finally {
            multicastSocket = null;
        }
    }

    void send(String msg) {
        if (out != null && conectado) {
            out.println(SecurityManager.wrapEncrypted(msg));
            appendChat("[você] " + msg);
        }
    }

    void desconectar() {
        try { if (socket != null) socket.close(); } catch (IOException ignored) {}
        fecharMulticast();
        conectado = false;
        Platform.runLater(this::mostrarTelaLogin);
    }

    // ── DIÁLOGOS ──────────────────────────────────────────────────────────────
    void dialogRelatorio() {
        Dialog<String> dlg = new Dialog<>();
        dlg.setTitle("Relatório Ambiental"); dlg.setHeaderText("Dados da leitura em campo:");

        GridPane g = new GridPane(); g.setHgap(12); g.setVgap(10); g.setPadding(new Insets(16));
        g.setStyle("-fx-background-color:"+bg2()+";");

        TextField fPH   = input2("ex: 7.2");
        TextField fDBO  = input2("ex: 42");
        TextField fTemp = input2("ex: 24");
        TextField fObs  = input2("observações");

        g.add(rotulo("pH:"),0,0); g.add(fPH,1,0);
        g.add(rotulo("DBO (mg/L):"),0,1); g.add(fDBO,1,1);
        g.add(rotulo("Temperatura (°C):"),0,2); g.add(fTemp,1,2);
        g.add(rotulo("Observações:"),0,3); g.add(fObs,1,3);

        dlg.getDialogPane().setContent(g);
        dlg.getDialogPane().setStyle("-fx-background-color:"+bg2()+";");
        ButtonType bt = new ButtonType("Enviar", ButtonBar.ButtonData.OK_DONE);
        dlg.getDialogPane().getButtonTypes().addAll(bt, ButtonType.CANCEL);

        dlg.setResultConverter(b -> b==bt
            ? "pH:" + fPH.getText() + ", DBO:" + fDBO.getText() + "mg/L, Temp:" + fTemp.getText() + "C" + (fObs.getText().isEmpty()?"": ", Obs:" + fObs.getText())
            : null);

        dlg.showAndWait().ifPresent(dados -> {
            send("/relatorio " + dados);
            // Atualizar gráfico local
            double ph  = parseVal(dados, "pH");
            double dbo = parseVal(dados, "DBO");
            leituraIdxCli++;
            String lbl = "#"+leituraIdxCli;
            if (ph > 0) { seriePHCli.getData().add(new XYChart.Data<>(lbl, ph*10)); if(seriePHCli.getData().size()>10) seriePHCli.getData().remove(0); }
            if (dbo > 0) { serieDBOCli.getData().add(new XYChart.Data<>(lbl, dbo)); if(serieDBOCli.getData().size()>10) serieDBOCli.getData().remove(0); }
        });
    }

    void dialogAlerta() {
        TextInputDialog d = new TextInputDialog("Descarte irregular detectado!");
        d.setTitle("Disparar Alerta"); d.setHeaderText("Alerta → todas equipes + multicast UDP:");
        d.showAndWait().ifPresent(m -> send("/alerta " + m));
    }

    void dialogArquivo() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Selecionar arquivo");
        fc.getExtensionFilters().addAll(
            new FileChooser.ExtensionFilter("Docs", "*.pdf","*.docx","*.xlsx","*.csv","*.txt"),
            new FileChooser.ExtensionFilter("Todos", "*.*"));
        java.io.File arq = fc.showOpenDialog(stage);
        if (arq != null) enviarArquivo(arq);
    }

    void enviarArquivo(java.io.File arq) {
        new Thread(() -> {
            try {
                Socket fs = new Socket(host, FILE_PORT);
                DataOutputStream dos = new DataOutputStream(fs.getOutputStream());
                dos.writeUTF(arq.getName()); dos.writeLong(arq.length());
                FileInputStream fis = new FileInputStream(arq);
                byte[] buf = new byte[4096]; int n;
                while ((n = fis.read(buf)) != -1) dos.write(buf, 0, n);
                fis.close(); dos.flush(); fs.close();
                send("/relatorio Arquivo enviado: " + arq.getName() + " (" + arq.length()/1024 + " KB)");
                appendChat("[Sistema] Arquivo enviado: " + arq.getName());
            } catch (IOException e) {
                appendChat("[Aviso] FileServer indisponível. Notificando via chat.");
                send("/relatorio Arquivo pendente: " + arq.getName());
            }
        }).start();
    }

    // ── HELPERS ───────────────────────────────────────────────────────────────
    void appendChat(String msg) {
        String ts = new SimpleDateFormat("HH:mm:ss").format(new Date());
        Platform.runLater(() -> {
            chatArea.appendText("[" + ts + "] " + msg + "\n");
        });
    }

    void flashAlerta() {
        Platform.runLater(() -> {
            FadeTransition ft = new FadeTransition(Duration.millis(180), root);
            ft.setFromValue(1.0); ft.setToValue(0.65); ft.setCycleCount(6); ft.setAutoReverse(true); ft.play();
        });
    }

    void rebuild() {
        root.setStyle(bg0());
        root.setTop(criarTopBar());
        root.setBottom(criarBottomBar());
        loginPane = criarLogin(); appPane = criarApp();
        appPane.setVisible(conectado); loginPane.setVisible(!conectado);
        mainStack.getChildren().setAll(appPane, loginPane);
    }

    void iniciarEscutaMulticast() {
        fecharMulticast();
        multicastThread = new Thread(this::escutarMulticast, "multicast-cli");
        multicastThread.setDaemon(true);
        multicastThread.start();
    }

    void fecharMulticast() {
        if (multicastThread != null) multicastThread.interrupt();
        if (multicastSocket != null && !multicastSocket.isClosed()) multicastSocket.close();
        multicastThread = null;
        multicastSocket = null;
    }

    void mostrarTelaLogin() {
        lbStatus.setText("DESCONECTADO");
        lbStatus.setTextFill(Color.web("#ef4444"));
        statusDot.setFill(Color.web("#ef4444"));
        loginPane = criarLogin();
        appPane.setVisible(false);
        loginPane.setVisible(true);
        mainStack.getChildren().setAll(appPane, loginPane);
    }

    @Override
    public void stop() {
        desconectar();
    }

    static double parseVal(String d, String campo) {
        try { return Double.parseDouble(d.split(campo+":")[1].split("[,\\s]")[0].trim().replaceAll("[^\\d.]","")); }
        catch (Exception e) { return 0; }
    }

    Label lbl(String t, int s, boolean b, String c) {
        Label l = new Label(t); l.setFont(Font.font("Arial",b?FontWeight.BOLD:FontWeight.NORMAL,s)); l.setTextFill(Color.web(c)); return l;
    }
    Label rotulo(String t) { return lbl(t, 12, false, tx2()); }
    TextField input(String p) {
        TextField tf = new TextField(); tf.setPromptText(p);
        tf.setStyle("-fx-background-color:"+bg3()+";-fx-text-fill:"+tx()+";-fx-border-color:"+bd()+";-fx-prompt-text-fill:"+tx2()+";-fx-padding:8;-fx-border-radius:5;-fx-background-radius:5;");
        return tf;
    }
    TextField input2(String p) {
        TextField tf = new TextField(); tf.setPromptText(p);
        tf.setStyle("-fx-background-color:"+bg3()+";-fx-text-fill:"+tx()+";-fx-border-color:"+bd()+";-fx-prompt-text-fill:"+tx2()+";");
        return tf;
    }
    Button aBtn(String t, String c) {
        Button b = new Button(t);
        b.setStyle("-fx-background-color:"+c+";-fx-text-fill:white;-fx-font-size:11;-fx-font-weight:bold;-fx-background-radius:5;-fx-padding:6 12;-fx-cursor:hand;");
        return b;
    }
    Button btn3(String t, String c, javafx.event.EventHandler<javafx.event.ActionEvent> h) {
        Button b = aBtn(t,c); b.setOnAction(h); return b;
    }
    Separator vsep() { return new Separator(Orientation.VERTICAL); }

    public static void main(String[] args) { launch(args); }
}
