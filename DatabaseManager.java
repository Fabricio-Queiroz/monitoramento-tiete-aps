import java.sql.*;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * MÓDULO DE BANCO DE DADOS — SQLite
 * Armazena histórico de mensagens, relatórios, alertas e sessões
 *
 * Dependência: sqlite-jdbc-3.x.jar no classpath
 * Download: https://github.com/xerial/sqlite-jdbc/releases
 */
public class DatabaseManager {

    private static final String DB_FILE = "monitoramento_tietê.db";
    private static final String JDBC_URL = "jdbc:sqlite:" + DB_FILE;
    private static volatile boolean disponivel;

    /** Inicializa banco e cria tabelas se não existirem */
    public static void inicializar() {
        try {
            Class.forName("org.sqlite.JDBC");
            try (Connection conn = abrirConexao()) {
                conn.setAutoCommit(true);
                criarTabelas(conn);
            }
            disponivel = true;
            System.out.println("[DB] Banco SQLite iniciado: " + DB_FILE);
        } catch (Exception e) {
            disponivel = false;
            System.err.println("[DB] Erro ao iniciar banco: " + e.getMessage());
            System.err.println("[DB] Certifique-se de ter sqlite-jdbc.jar no classpath.");
        }
    }

    private static Connection abrirConexao() throws SQLException {
        Connection conn = DriverManager.getConnection(JDBC_URL);
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA busy_timeout = 5000");
        }
        return conn;
    }

    private static void criarTabelas(Connection conn) throws SQLException {
        Statement st = conn.createStatement();

        // Tabela de mensagens gerais
        st.execute("""
            CREATE TABLE IF NOT EXISTS mensagens (
                id        INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp TEXT    NOT NULL,
                remetente TEXT    NOT NULL,
                tipo      TEXT    NOT NULL,
                conteudo  TEXT    NOT NULL
            )
        """);

        // Tabela de leituras ambientais (relatórios)
        st.execute("""
            CREATE TABLE IF NOT EXISTS leituras (
                id          INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp   TEXT    NOT NULL,
                inspetor    TEXT    NOT NULL,
                local       TEXT,
                ph          REAL,
                dbo         REAL,
                temperatura REAL,
                observacao  TEXT
            )
        """);

        // Tabela de alertas
        st.execute("""
            CREATE TABLE IF NOT EXISTS alertas (
                id        INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp TEXT    NOT NULL,
                origem    TEXT    NOT NULL,
                mensagem  TEXT    NOT NULL,
                tipo      TEXT    DEFAULT 'CAMPO',
                enviado_email INTEGER DEFAULT 0
            )
        """);

        // Tabela de sessões de usuários
        st.execute("""
            CREATE TABLE IF NOT EXISTS sessoes (
                id         INTEGER PRIMARY KEY AUTOINCREMENT,
                usuario    TEXT    NOT NULL,
                login_at   TEXT    NOT NULL,
                logout_at  TEXT,
                ip_origem  TEXT
            )
        """);

        st.close();
    }

    /** Salva mensagem geral no banco */
    public static void salvarMensagem(String remetente, String tipo, String conteudo) {
        if (!disponivel) return;
        try (Connection conn = abrirConexao();
             PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO mensagens (timestamp, remetente, tipo, conteudo) VALUES (?,?,?,?)"
            )) {
            ps.setString(1, agora());
            ps.setString(2, remetente);
            ps.setString(3, tipo);
            ps.setString(4, conteudo);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("[DB] Erro ao salvar mensagem: " + e.getMessage());
        }
    }

    /** Salva leitura ambiental no banco */
    public static void salvarLeitura(String inspetor, String local,
                                     double ph, double dbo, double temp, String obs) {
        if (!disponivel) return;
        try (Connection conn = abrirConexao();
             PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO leituras (timestamp,inspetor,local,ph,dbo,temperatura,observacao) VALUES (?,?,?,?,?,?,?)"
            )) {
            ps.setString(1, agora());
            ps.setString(2, inspetor);
            ps.setString(3, local);
            ps.setDouble(4, ph);
            ps.setDouble(5, dbo);
            ps.setDouble(6, temp);
            ps.setString(7, obs);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("[DB] Erro ao salvar leitura: " + e.getMessage());
        }
    }

    /** Salva alerta no banco */
    public static int salvarAlerta(String origem, String mensagem, String tipo) {
        if (!disponivel) return -1;
        try (Connection conn = abrirConexao();
             PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO alertas (timestamp,origem,mensagem,tipo) VALUES (?,?,?,?)",
                Statement.RETURN_GENERATED_KEYS
            )) {
            ps.setString(1, agora());
            ps.setString(2, origem);
            ps.setString(3, mensagem);
            ps.setString(4, tipo);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                return rs.next() ? rs.getInt(1) : -1;
            }
        } catch (SQLException e) {
            System.err.println("[DB] Erro ao salvar alerta: " + e.getMessage());
            return -1;
        }
    }

    /** Marca alerta como notificado por e-mail */
    public static void marcarAlertaEmailEnviado(int alertaId) {
        if (!disponivel) return;
        try (Connection conn = abrirConexao();
             PreparedStatement ps = conn.prepareStatement(
                "UPDATE alertas SET enviado_email=1 WHERE id=?"
            )) {
            ps.setInt(1, alertaId);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("[DB] Erro ao marcar alerta: " + e.getMessage());
        }
    }

    /** Registra início de sessão */
    public static void registrarLogin(String usuario, String ip) {
        if (!disponivel) return;
        try (Connection conn = abrirConexao();
             PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO sessoes (usuario, login_at, ip_origem) VALUES (?,?,?)"
            )) {
            ps.setString(1, usuario); ps.setString(2, agora()); ps.setString(3, ip);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("[DB] Erro ao registrar login: " + e.getMessage());
        }
    }

    /** Registra fim de sessão */
    public static void registrarLogout(String usuario) {
        if (!disponivel) return;
        try (Connection conn = abrirConexao();
             PreparedStatement ps = conn.prepareStatement(
                "UPDATE sessoes SET logout_at=? WHERE usuario=? AND logout_at IS NULL"
            )) {
            ps.setString(1, agora()); ps.setString(2, usuario);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("[DB] Erro ao registrar logout: " + e.getMessage());
        }
    }

    /** Retorna últimas N leituras de um inspetor */
    public static List<Map<String,Object>> ultimasLeituras(String inspetor, int limite) {
        List<Map<String,Object>> lista = new ArrayList<>();
        if (!disponivel) return lista;
        try (Connection conn = abrirConexao();
             PreparedStatement ps = conn.prepareStatement(
                "SELECT * FROM leituras WHERE inspetor=? ORDER BY id DESC LIMIT ?"
            )) {
            ps.setString(1, inspetor); ps.setInt(2, limite);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String,Object> row = new LinkedHashMap<>();
                    row.put("timestamp",   rs.getString("timestamp"));
                    row.put("ph",          rs.getDouble("ph"));
                    row.put("dbo",         rs.getDouble("dbo"));
                    row.put("temperatura", rs.getDouble("temperatura"));
                    row.put("observacao",  rs.getString("observacao"));
                    lista.add(row);
                }
            }
        } catch (SQLException e) {
            System.err.println("[DB] Erro ao consultar leituras: " + e.getMessage());
        }
        return lista;
    }

    /** Retorna total de alertas do dia */
    public static int totalAlertasHoje() {
        if (!disponivel) return 0;
        try (Connection conn = abrirConexao();
             PreparedStatement ps = conn.prepareStatement(
                 "SELECT COUNT(*) FROM alertas WHERE timestamp LIKE ?"
             )) {
            String hoje = new SimpleDateFormat("yyyy-MM-dd").format(new java.util.Date());
            ps.setString(1, hoje + "%");
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) { return 0; }
    }

    /** Exporta relatório do dia em CSV */
    public static String exportarCSV() {
        if (!disponivel) return "Banco não disponível.";
        StringBuilder sb = new StringBuilder();
        sb.append("timestamp,inspetor,local,ph,dbo,temperatura,observacao\n");
        try (Connection conn = abrirConexao();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM leituras ORDER BY id DESC LIMIT 100")) {
            while (rs.next()) {
                sb.append(csv(rs.getString("timestamp"))).append(",")
                  .append(csv(rs.getString("inspetor"))).append(",")
                  .append(csv(rs.getString("local"))).append(",")
                  .append(rs.getDouble("ph")).append(",")
                  .append(rs.getDouble("dbo")).append(",")
                  .append(rs.getDouble("temperatura")).append(",")
                  .append(csv(rs.getString("observacao"))).append("\n");
            }
        } catch (SQLException e) {
            System.err.println("[DB] Erro ao exportar: " + e.getMessage());
        }
        return sb.toString();
    }

    /** Encerra conexão com o banco */
    public static void fechar() {
        disponivel = false;
    }

    private static String agora() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date());
    }

    private static String csv(String valor) {
        if (valor == null) return "\"\"";
        String sanitizado = valor;
        if (!sanitizado.isEmpty()) {
            char inicial = sanitizado.charAt(0);
            if (inicial == '=' || inicial == '+' || inicial == '-' || inicial == '@') {
                sanitizado = "'" + sanitizado;
            }
        }
        sanitizado = sanitizado.replace("\"", "\"\"");
        return "\"" + sanitizado + "\"";
    }
}
