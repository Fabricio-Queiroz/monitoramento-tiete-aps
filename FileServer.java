import java.net.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * SERVIDOR DE TRANSFERÊNCIA DE ARQUIVOS
 * Recebe relatórios técnicos, planilhas e documentos enviados pelos inspetores
 * Opera na porta 5001 (TCP)
 */
public class FileServer {

    private static final int FILE_PORT = 5001;
    private static final String DIR_RECEBIDOS = "arquivos_recebidos/";

    public static void main(String[] args) throws IOException {
        new File(DIR_RECEBIDOS).mkdirs();
        System.out.println("[FileServer] Aguardando arquivos na porta " + FILE_PORT);

        ServerSocket serverSocket = new ServerSocket(FILE_PORT);
        while (true) {
            Socket client = serverSocket.accept();
            new Thread(() -> receberArquivo(client)).start();
        }
    }

    static void receberArquivo(Socket socket) {
        try (Socket client = socket;
             DataInputStream dis = new DataInputStream(client.getInputStream())) {
            // Extrai apenas o nome do arquivo (remove qualquer caminho) — evita path traversal
            String nome   = new File(dis.readUTF()).getName();
            long tamanho  = dis.readLong();

            if (nome.isEmpty() || nome.equals(".") || nome.equals("..") || tamanho < 0) {
                System.err.println("[FileServer] Nome de arquivo inválido rejeitado.");
                return;
            }

            String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
            String destino   = DIR_RECEBIDOS + timestamp + "_" + nome;

            try (FileOutputStream fos = new FileOutputStream(destino)) {
                byte[] buf = new byte[4096];
                long restante = tamanho;
                int lidos;
                while (restante > 0 && (lidos = dis.read(buf, 0, (int) Math.min(buf.length, restante))) != -1) {
                    fos.write(buf, 0, lidos);
                    restante -= lidos;
                }

                if (restante != 0) {
                    fos.flush();
                    new File(destino).delete();
                    System.err.println("[FileServer] Transferência incompleta rejeitada: " + nome);
                    return;
                }
            }
            System.out.println("[FileServer] Arquivo recebido: " + destino + " (" + tamanho + " bytes)");
        } catch (IOException e) {
            System.err.println("[FileServer] Erro: " + e.getMessage());
        }
    }
}
