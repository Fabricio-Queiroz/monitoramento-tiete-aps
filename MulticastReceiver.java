import java.net.*;
import java.io.*;

/**
 * RECEPTOR MULTICAST UDP
 * Demonstra a funcionalidade de disseminação simultânea de alertas
 * para todas as equipes de campo (multicast UDP)
 *
 * Pode ser executado independentemente para monitorar alertas
 */
public class MulticastReceiver {

    private static final int MULTICAST_PORT = 6000;
    private static final String MULTICAST_GROUP = "230.0.0.1";

    public static void main(String[] args) {
        System.out.println("[MulticastReceiver] Entrando no grupo " + MULTICAST_GROUP + ":" + MULTICAST_PORT);
        try {
            MulticastSocket socket = new MulticastSocket(MULTICAST_PORT);
            InetAddress grupo = InetAddress.getByName(MULTICAST_GROUP);
            // joinGroup(SocketAddress, NetworkInterface) — API não depreciada no Java 17+
            socket.joinGroup(new InetSocketAddress(grupo, MULTICAST_PORT), null);

            byte[] buffer = new byte[1024];
            System.out.println("[MulticastReceiver] Aguardando alertas...");
            while (true) {
                DatagramPacket pacote = new DatagramPacket(buffer, buffer.length);
                socket.receive(pacote);
                String alerta = new String(pacote.getData(), 0, pacote.getLength());
                System.out.println("\n*** ALERTA AMBIENTAL RECEBIDO ***");
                System.out.println("De: " + pacote.getAddress().getHostAddress());
                System.out.println("Mensagem: " + alerta);
                System.out.println("*********************************\n");
            }
        } catch (IOException e) {
            System.err.println("[MulticastReceiver] Erro: " + e.getMessage());
        }
    }
}
