import java.net.*;
import java.io.*;
import java.util.*;
import java.text.SimpleDateFormat;
import java.util.concurrent.*;

/**
 * PLATAFORMA INTELIGENTE DE COMUNICAÇÃO EM REDE
 * Monitoramento Ambiental - Rio Tietê
 * Secretaria de Estado do Meio Ambiente - SP
 *
 * Servidor Central TCP/IP com:
 *  - Autenticação AES-256 por usuário/senha
 *  - Criptografia de todas as mensagens TCP
 *  - Persistência SQLite via DatabaseManager
 *  - Alertas via multicast UDP
 *  - Log automático em arquivo (flush a cada 10 mensagens e ao desconectar)
 */
public class MonitorServer {

    private static final int PORT = 5000;
    private static final int MULTICAST_PORT = 6000;
    private static final String MULTICAST_GROUP = "230.0.0.1";

    static Map<String, PrintWriter> clientes = new ConcurrentHashMap<>();
    private static List<String> logMensagens = Collections.synchronizedList(new ArrayList<>());
    private static int mensagensSemSalvar = 0;
    private static final int LOG_FLUSH_INTERVAL = 10;

    public static void main(String[] args) throws IOException {
        System.out.println("╔══════════════════════════════════════════════════════════╗");
        System.out.println("║  SISTEMA DE MONITORAMENTO AMBIENTAL - RIO TIETÊ         ║");
        System.out.println("║  Secretaria de Estado do Meio Ambiente de SP            ║");
        System.out.println("╚══════════════════════════════════════════════════════════╝");

        DatabaseManager.inicializar();

        System.out.println("Servidor iniciado na porta " + PORT);

        ServerSocket serverSocket = new ServerSocket(PORT);

        // Thread de comandos administrativos
        new Thread(() -> {
            Scanner scanner = new Scanner(System.in);
            System.out.println("Comandos: ALERTA <msg> | LISTAR | SAIR");
            while (true) {
                String cmd = scanner.nextLine().trim();
                if (cmd.startsWith("ALERTA ")) {
                    String msg = cmd.substring(7);
                    enviarMulticast("[ALERTA AMBIENTAL] " + msg);
                    broadcast("[ALERTA DO SERVIDOR] " + msg, null);
                    int id = DatabaseManager.salvarAlerta("SERVIDOR", msg, "SERVIDOR");
                    System.out.println("[EMAIL-DEMO] Alerta enviado para secretaria.meioambiente@sp.gov.br — " + msg);
                    if (id > 0) DatabaseManager.marcarAlertaEmailEnviado(id);
                } else if (cmd.equalsIgnoreCase("LISTAR")) {
                    System.out.println("Clientes conectados: " + clientes.keySet());
                } else if (cmd.equalsIgnoreCase("SAIR")) {
                    salvarLog();
                    DatabaseManager.fechar();
                    System.exit(0);
                }
            }
        }).start();

        // Aceitar conexões
        while (true) {
            Socket clientSocket = serverSocket.accept();
            new Thread(new TratadorCliente(clientSocket)).start();
        }
    }

    /** Envia mensagem criptografada para todos os clientes conectados */
    static synchronized void broadcast(String mensagem, String remetente) {
        String timestamp = new SimpleDateFormat("HH:mm:ss").format(new Date());
        String msgFmt  = "[" + timestamp + "] " + mensagem;
        String msgEnc  = SecurityManager.wrapEncrypted(msgFmt);

        logMensagens.add(msgFmt);
        DatabaseManager.salvarMensagem(remetente != null ? remetente : "SERVIDOR", "BROADCAST", mensagem);

        for (Map.Entry<String, PrintWriter> entry : clientes.entrySet()) {
            if (!entry.getKey().equals(remetente)) {
                entry.getValue().println(msgEnc);
            }
        }
        System.out.println("[BROADCAST] " + msgFmt);

        mensagensSemSalvar++;
        if (mensagensSemSalvar >= LOG_FLUSH_INTERVAL) {
            salvarLog();
            mensagensSemSalvar = 0;
        }
    }

    /** Envia alerta via Multicast UDP */
    static void enviarMulticast(String alerta) {
        try {
            InetAddress grupo = InetAddress.getByName(MULTICAST_GROUP);
            DatagramSocket socket = new DatagramSocket();
            byte[] dados = alerta.getBytes();
            DatagramPacket pacote = new DatagramPacket(dados, dados.length, grupo, MULTICAST_PORT);
            socket.send(pacote);
            socket.close();
            System.out.println("[MULTICAST ENVIADO] " + alerta);
        } catch (IOException e) {
            System.err.println("Erro no multicast: " + e.getMessage());
        }
    }

    /** Salva log de mensagens em arquivo */
    static synchronized void salvarLog() {
        if (logMensagens.isEmpty()) return;
        try (PrintWriter pw = new PrintWriter(new FileWriter("log_monitoramento.txt", true))) {
            for (String msg : logMensagens) pw.println(msg);
            logMensagens.clear();
        } catch (IOException e) {
            System.err.println("Erro ao salvar log: " + e.getMessage());
        }
    }

    static void registrarCliente(String nome, PrintWriter out) {
        clientes.put(nome, out);
        System.out.println("[+] Cliente registrado: " + nome + " | Total: " + clientes.size());
    }

    static boolean clienteConectado(String nome) {
        return clientes.keySet().stream().anyMatch(cliente -> cliente.equalsIgnoreCase(nome));
    }

    static void removerCliente(String nome) {
        clientes.remove(nome);
        System.out.println("[-] Cliente desconectado: " + nome + " | Total: " + clientes.size());
        salvarLog();
    }
}

/** Trata cada cliente em thread separada */
class TratadorCliente implements Runnable {
    private Socket socket;
    private String nomeInspetor;
    private String token;
    private PrintWriter out;
    private BufferedReader in;

    TratadorCliente(Socket socket) {
        this.socket = socket;
    }

    @Override
    public void run() {
        try {
            in  = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            out = new PrintWriter(socket.getOutputStream(), true);

            // ── Handshake de autenticação ────────────────────────────────────
            out.println("AUTH_REQUEST");

            String authLine = in.readLine();
            if (authLine != null) authLine = authLine.trim();
            if (authLine == null || !authLine.startsWith(SecurityManager.CMD_AUTH)) {
                out.println(SecurityManager.CMD_FAIL);
                socket.close();
                return;
            }

            // Formato: AUTH:<usuario>:<senha>
            String[] parts = authLine.substring(SecurityManager.CMD_AUTH.length()).split(":", 2);
            if (parts.length < 2) {
                out.println(SecurityManager.CMD_FAIL);
                socket.close();
                return;
            }

            if (MonitorServer.clienteConectado(parts[0])) {
                out.println(SecurityManager.CMD_FAIL);
                System.out.println("[AUTH] Usuário já conectado: " + parts[0]);
                socket.close();
                return;
            }

            token = SecurityManager.autenticar(parts[0], parts[1]);
            if (token == null) {
                out.println(SecurityManager.CMD_FAIL);
                System.out.println("[AUTH] Falha: " + parts[0] + " | " + socket.getInetAddress().getHostAddress());
                socket.close();
                return;
            }

            nomeInspetor = parts[0];
            out.println(SecurityManager.CMD_OK + token);

            // ── Sessão autenticada ────────────────────────────────────────────
            MonitorServer.registrarCliente(nomeInspetor, out);
            DatabaseManager.registrarLogin(nomeInspetor, socket.getInetAddress().getHostAddress());
            out.println(SecurityManager.wrapEncrypted("SERVIDOR: Bem-vindo, " + nomeInspetor + "! Canal AES-256 ativo."));
            MonitorServer.broadcast(">> " + nomeInspetor + " entrou no sistema.", nomeInspetor);

            String linha;
            while ((linha = in.readLine()) != null) {
                String msg = SecurityManager.unwrapDecryptStrict(linha);
                if (msg == null) {
                    out.println(SecurityManager.wrapEncrypted("SERVIDOR: Mensagem rejeitada. Use o canal criptografado."));
                    continue;
                }
                processarMensagem(msg);
            }

        } catch (IOException e) {
            System.err.println("Conexão encerrada: " + (nomeInspetor != null ? nomeInspetor : socket.getInetAddress()));
        } finally {
            if (nomeInspetor != null) {
                MonitorServer.removerCliente(nomeInspetor);
                DatabaseManager.registrarLogout(nomeInspetor);
                if (token != null) SecurityManager.encerrarSessao(token);
                MonitorServer.broadcast(">> " + nomeInspetor + " saiu do sistema.", null);
            }
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    private void processarMensagem(String linha) {
        if (linha == null) return;

        if (linha.startsWith("/relatorio ")) {
            String dados = linha.substring(11);
            String msg = "[RELATÓRIO - " + nomeInspetor + "] " + dados;
            MonitorServer.broadcast(msg, null);
            // Salva leitura estruturada no banco
            double ph   = parseVal(dados, "pH");
            double dbo  = parseVal(dados, "DBO");
            double temp = parseVal(dados, "Temp");
            DatabaseManager.salvarLeitura(nomeInspetor, "campo", ph, dbo, temp, dados);
            System.out.println("[RELATÓRIO RECEBIDO] " + msg);

        } else if (linha.startsWith("/alerta ")) {
            String alerta = linha.substring(8);
            String msgAlerta = "[ALERTA de " + nomeInspetor + "] " + alerta;
            MonitorServer.broadcast(msgAlerta, null);
            MonitorServer.enviarMulticast(msgAlerta);
            int id = DatabaseManager.salvarAlerta(nomeInspetor, alerta, "CAMPO");
            System.out.println("[EMAIL-DEMO] Alerta de " + nomeInspetor + " enviado para secretaria.meioambiente@sp.gov.br");
            if (id > 0) DatabaseManager.marcarAlertaEmailEnviado(id);

        } else if (linha.equalsIgnoreCase("/status")) {
            out.println(SecurityManager.wrapEncrypted("SERVIDOR: Clientes ativos: " + MonitorServer.clientes.keySet()));

        } else {
            MonitorServer.broadcast("[" + nomeInspetor + "]: " + linha, nomeInspetor);
        }
    }

    private static double parseVal(String dados, String campo) {
        try {
            if (!dados.contains(campo + ":")) return 0;
            return Double.parseDouble(
                dados.split(campo + ":")[1].split("[,\\s]")[0].trim().replaceAll("[^\\d.]", "")
            );
        } catch (Exception e) { return 0; }
    }
}
