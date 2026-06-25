import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * MÓDULO DE NOTIFICAÇÃO POR E-MAIL
 * Versão demo: simula envio sem dependência de javax.mail.
 *
 * Para ativar SMTP real:
 *   1. Baixe jakarta.mail.jar em https://eclipse-ee4j.github.io/mail/
 *   2. Adicione ao classpath e substitua os métodos abaixo pela implementação SMTP.
 *
 * Configuração SMTP (quando ativar):
 *   SMTP_HOST  = smtp.gmail.com
 *   SMTP_PORT  = 587
 *   EMAIL_ORIG = monitoramento.tietê@gmail.com
 *   EMAIL_DEST = secretaria.meioambiente@sp.gov.br
 */
public class EmailAlertService {

    private static final String EMAIL_DESTINO = "secretaria.meioambiente@sp.gov.br";
    private static final String EMAIL_ORIGEM  = "monitoramento.tietê@gmail.com";

    private static boolean inicializado = false;

    /** Inicializa o serviço (demo: apenas loga no console) */
    public static void inicializar() {
        inicializado = true;
        System.out.println("[EMAIL] Serviço inicializado em modo demo.");
        System.out.println("[EMAIL] Para SMTP real adicione jakarta.mail.jar ao classpath.");
    }

    /**
     * Envia alerta crítico (demo: imprime no console).
     * @return true sempre em modo demo
     */
    public static boolean enviarAlertaCritico(String origem, String mensagem, String dados) {
        return enviarAlertaDemo(origem, mensagem + " | " + dados);
    }

    /**
     * Envia relatório CSV (demo: imprime resumo no console).
     * @return true sempre em modo demo
     */
    public static boolean enviarRelatorioCSV(String csv) {
        if (!inicializado) return false;
        int linhas = csv.split("\n").length - 1;
        String data = new SimpleDateFormat("dd/MM/yyyy").format(new Date());
        System.out.println("╔══════════════════════════════════════════════════╗");
        System.out.println("║  [DEMO EMAIL] Relatório CSV seria enviado:       ║");
        System.out.printf( "║  Para:  %-41s║%n", EMAIL_DESTINO);
        System.out.printf( "║  Data:  %-41s║%n", data);
        System.out.printf( "║  Dados: %-41s║%n", linhas + " leituras");
        System.out.println("╚══════════════════════════════════════════════════╝");
        return true;
    }

    /** Modo de demonstração: simula o envio imprimindo no console */
    public static boolean enviarAlertaDemo(String origem, String mensagem) {
        if (!inicializado) return false;
        String ts = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss").format(new Date());
        System.out.println("╔══════════════════════════════════════════════════╗");
        System.out.println("║  [DEMO EMAIL] Alerta crítico seria enviado:      ║");
        System.out.printf( "║  Para:  %-41s║%n", EMAIL_DESTINO);
        System.out.printf( "║  De:    %-41s║%n", origem);
        System.out.printf( "║  Hora:  %-41s║%n", ts);
        System.out.printf( "║  Msg:   %-41s║%n", mensagem.length() > 41 ? mensagem.substring(0,38)+"..." : mensagem);
        System.out.println("╚══════════════════════════════════════════════════╝");
        return true;
    }
}
