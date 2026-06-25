import java.net.*;
import java.io.*;
import java.util.Scanner;

/**
 * CLIENTE - PLATAFORMA DE MONITORAMENTO AMBIENTAL
 * Usado pelos inspetores no campo (indústrias ao longo do Rio Tietê)
 *
 * Funcionalidades:
 *  - Autenticação com usuário/senha (protocolo AUTH:)
 *  - Criptografia AES-256 em todas as mensagens TCP
 *  - Recepção de alertas multicast UDP
 *  - Transferência de arquivos via FileServer (porta 5001)
 */
public class MonitorClient {

    private static final String HOST = "localhost"; // Trocar pelo IP do servidor
    private static final int PORT = 5000;
    private static final int MULTICAST_PORT = 6000;
    private static final String MULTICAST_GROUP = "230.0.0.1";

    private Socket socket;
    private PrintWriter out;
    private BufferedReader in;
    private String nomeInspetor;

    public static void main(String[] args) {
        new MonitorClient().iniciar();
    }

    void iniciar() {
        System.out.println("╔══════════════════════════════════════════════╗");
        System.out.println("║  CLIENTE - MONITORAMENTO RIO TIETÊ          ║");
        System.out.println("╚══════════════════════════════════════════════╝");

        Scanner scanner = new Scanner(System.in);
        System.out.print("Usuário: ");
        nomeInspetor = scanner.nextLine().trim();
        System.out.print("Senha: ");
        String senha = scanner.nextLine().trim();

        try {
            socket = new Socket(HOST, PORT);
            out    = new PrintWriter(socket.getOutputStream(), true);
            in     = new BufferedReader(new InputStreamReader(socket.getInputStream()));

            System.out.println("Conectado ao servidor " + HOST + ":" + PORT);

            // ── Handshake de autenticação ─────────────────────────────────────
            // Feito na thread principal ANTES de iniciar threads receptoras,
            // evitando a race condition onde duas threads leriam do mesmo stream.
            String prompt = in.readLine(); // "AUTH_REQUEST"
            if (!"AUTH_REQUEST".equals(prompt)) {
                System.err.println("Protocolo inesperado: " + prompt);
                return;
            }

            out.println(SecurityManager.CMD_AUTH + nomeInspetor + ":" + senha);
            String resp = in.readLine();

            if (resp == null || resp.equals(SecurityManager.CMD_FAIL)) {
                System.err.println("Autenticação falhou. Verifique usuário e senha.");
                return;
            }

            String token = resp.substring(SecurityManager.CMD_OK.length());
            System.out.println("Autenticado! Token: " + token.substring(0, 8) + "... | Canal AES-256 ativo.");

            // ── Só agora inicia threads receptoras ────────────────────────────
            new Thread(this::receberMensagens).start();
            new Thread(this::escutarMulticast).start();

            System.out.println("\nComandos disponíveis:");
            System.out.println("  /relatorio pH:6.2, DBO:45mg/L, Temp:24C  - Envia leitura");
            System.out.println("  /alerta <msg>                              - Dispara alerta geral");
            System.out.println("  /arquivo <caminho>                         - Envia arquivo");
            System.out.println("  /status                                    - Lista equipes conectadas");
            System.out.println("  /sair                                      - Encerra a conexão");
            System.out.println("  <texto>                                    - Mensagem geral\n");

            while (true) {
                String entrada = scanner.nextLine().trim();
                if (entrada.equalsIgnoreCase("/sair")) {
                    break;
                } else if (entrada.startsWith("/arquivo ")) {
                    enviarArquivo(entrada.substring(9).trim());
                } else {
                    out.println(SecurityManager.wrapEncrypted(entrada));
                }
            }

        } catch (ConnectException e) {
            System.err.println("Não foi possível conectar ao servidor. Verifique se está ativo.");
        } catch (IOException e) {
            System.err.println("Erro de conexão: " + e.getMessage());
        } finally {
            encerrar();
        }
    }

    /** Recebe e exibe mensagens enviadas pelo servidor (descriptografando) */
    void receberMensagens() {
        try {
            String msg;
            while ((msg = in.readLine()) != null) {
                System.out.println(SecurityManager.unwrapDecrypt(msg));
            }
        } catch (IOException e) {
            System.out.println("[Conexão com servidor encerrada]");
        }
    }

    /** Ouve alertas multicast UDP — joinGroup atualizado para API não depreciada */
    void escutarMulticast() {
        try {
            MulticastSocket mSocket = new MulticastSocket(MULTICAST_PORT);
            InetAddress grupo = InetAddress.getByName(MULTICAST_GROUP);
            mSocket.joinGroup(new InetSocketAddress(grupo, MULTICAST_PORT), null);
            byte[] buffer = new byte[1024];
            System.out.println("[MULTICAST] Escutando alertas no grupo " + MULTICAST_GROUP);
            while (true) {
                DatagramPacket pacote = new DatagramPacket(buffer, buffer.length);
                mSocket.receive(pacote);
                String alerta = new String(pacote.getData(), 0, pacote.getLength());
                System.out.println("\n*** ALERTA MULTICAST: " + alerta + " ***\n");
            }
        } catch (IOException e) {
            System.err.println("Erro multicast: " + e.getMessage());
        }
    }

    /** Envia arquivo para o FileServer via TCP (porta 5001) */
    void enviarArquivo(String caminho) {
        File arquivo = new File(caminho);
        if (!arquivo.exists()) {
            System.out.println("Arquivo não encontrado: " + caminho);
            return;
        }
        try {
            Socket fileSocket = new Socket(HOST, PORT + 1);
            DataOutputStream dos = new DataOutputStream(fileSocket.getOutputStream());
            dos.writeUTF(arquivo.getName());
            dos.writeLong(arquivo.length());
            FileInputStream fis = new FileInputStream(arquivo);
            byte[] buf = new byte[4096];
            int lidos;
            long total = 0;
            while ((lidos = fis.read(buf)) != -1) {
                dos.write(buf, 0, lidos);
                total += lidos;
            }
            fis.close();
            dos.flush();
            fileSocket.close();
            System.out.println("Arquivo enviado: " + arquivo.getName() + " (" + total + " bytes)");
            out.println(SecurityManager.wrapEncrypted("/relatorio Arquivo enviado: " + arquivo.getName() + " [" + total + " bytes]"));
        } catch (IOException e) {
            System.err.println("Erro ao enviar arquivo: " + e.getMessage());
            out.println(SecurityManager.wrapEncrypted("/relatorio Arquivo pendente de envio: " + arquivo.getName()));
        }
    }

    void encerrar() {
        try {
            if (socket != null && !socket.isClosed()) socket.close();
        } catch (IOException ignored) {}
        System.out.println("Conexão encerrada. Até logo, " + nomeInspetor + "!");
    }
}
