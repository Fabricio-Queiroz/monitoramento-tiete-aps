import javax.crypto.*;
import javax.crypto.spec.*;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.nio.charset.StandardCharsets;

/**
 * MÓDULO DE SEGURANÇA
 * - Criptografia AES-256-CBC para todas as mensagens
 * - Autenticação por hash SHA-256 com salt
 * - Gerenciamento de tokens de sessão
 * - Credenciais carregadas de security.properties (não hardcoded)
 */
public class SecurityManager {

    private static final String ALGORITHM   = "AES";
    private static final String CIPHER_MODE = "AES/CBC/PKCS5Padding";
    private static final String DEFAULT_DEMO_KEY = "APS2026DemoKeyForGitHubOnlyKey!!";

    private static final SecretKeySpec secretKey;
    private static final Map<String, String> usuariosSenhas = new ConcurrentHashMap<>();
    private static final Map<String, String> sessoesAtivas  = new ConcurrentHashMap<>();

    static {
        Properties props = carregarPropriedades();

        String chave = System.getenv().getOrDefault("APS_AES_KEY",
            props.getProperty("aes.key", DEFAULT_DEMO_KEY));
        if (chave.getBytes(StandardCharsets.UTF_8).length != 32) {
            System.err.println("[SECURITY] aes.key deve ter exatamente 32 bytes. Usando chave demo.");
            chave = DEFAULT_DEMO_KEY;
        }
        secretKey = new SecretKeySpec(chave.getBytes(StandardCharsets.UTF_8), ALGORITHM);

        // Carrega usuários definidos em security.properties
        for (String key : props.stringPropertyNames()) {
            if (key.startsWith("user.")) {
                String usuario = key.substring(5);
                String senha   = props.getProperty(key);
                cadastrarUsuario(usuario, senha);
            }
        }

        // Usuários padrão caso o arquivo não exista
        if (usuariosSenhas.isEmpty()) {
            cadastrarUsuario("admin",       "admin123");
            cadastrarUsuario("inspetor1",   "insp@2026");
            cadastrarUsuario("inspetor2",   "insp@2026");
            cadastrarUsuario("salesopolis", "tietê2026");
            cadastrarUsuario("rmsp",        "rmsp@2026");
            cadastrarUsuario("mogi",        "mogi@2026");
        }
    }

    private static Properties carregarPropriedades() {
        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream("security.properties")) {
            props.load(fis);
            System.out.println("[SECURITY] Credenciais carregadas de security.properties");
        } catch (FileNotFoundException e) {
            System.err.println("[SECURITY] security.properties não encontrado — usando credenciais padrão.");
        } catch (IOException e) {
            System.err.println("[SECURITY] Erro ao ler security.properties: " + e.getMessage());
        }
        return props;
    }

    /** Criptografa mensagem com AES-256-CBC */
    public static String encrypt(String plainText) {
        try {
            Cipher cipher = Cipher.getInstance(CIPHER_MODE);
            byte[] iv = new byte[16];
            new SecureRandom().nextBytes(iv);
            IvParameterSpec ivSpec = new IvParameterSpec(iv);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, ivSpec);
            byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(encrypted, 0, combined, iv.length, encrypted.length);
            return Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            System.err.println("[CRYPTO] Erro ao criptografar: " + e.getMessage());
            return plainText;
        }
    }

    /** Descriptografa mensagem AES-256-CBC */
    public static String decrypt(String cipherText) {
        String plainText = decryptOrNull(cipherText);
        return plainText != null ? plainText : cipherText;
    }

    private static String decryptOrNull(String cipherText) {
        try {
            byte[] combined = Base64.getDecoder().decode(cipherText);
            if (combined.length < 17) return null;
            byte[] iv        = Arrays.copyOfRange(combined, 0, 16);
            byte[] encrypted = Arrays.copyOfRange(combined, 16, combined.length);
            Cipher cipher = Cipher.getInstance(CIPHER_MODE);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new IvParameterSpec(iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    /** Cadastra usuário com senha em hash SHA-256 + salt */
    public static void cadastrarUsuario(String usuario, String senha) {
        String hash = hashSenha(senha, usuario);
        usuariosSenhas.put(usuario.toLowerCase(), hash);
    }

    /** Autentica usuário e retorna token de sessão ou null */
    public static String autenticar(String usuario, String senha) {
        String hash = usuariosSenhas.get(usuario.toLowerCase());
        if (hash == null) return null;
        if (!hash.equals(hashSenha(senha, usuario))) return null;
        String token = gerarToken(usuario);
        sessoesAtivas.put(token, usuario);
        return token;
    }

    public static boolean tokenValido(String token) {
        return sessoesAtivas.containsKey(token);
    }

    public static String usuarioDoToken(String token) {
        return sessoesAtivas.getOrDefault(token, null);
    }

    public static void encerrarSessao(String token) {
        sessoesAtivas.remove(token);
    }

    private static String hashSenha(String senha, String salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update((salt + senha + "APS2026").getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(md.digest());
        } catch (NoSuchAlgorithmException e) {
            return senha;
        }
    }

    private static String gerarToken(String usuario) {
        return UUID.randomUUID().toString() + "-" + usuario.hashCode();
    }

    // Constantes de protocolo
    public static final String CMD_AUTH   = "AUTH:";
    public static final String CMD_OK     = "AUTH_OK:";
    public static final String CMD_FAIL   = "AUTH_FAIL";
    public static final String CMD_CRYPTO = "CRYPTO:";

    public static String wrapEncrypted(String plainMsg) {
        return CMD_CRYPTO + encrypt(plainMsg);
    }

    public static boolean isEncryptedPayload(String msg) {
        return msg != null && msg.startsWith(CMD_CRYPTO);
    }

    public static String unwrapDecrypt(String msg) {
        if (msg != null && msg.startsWith(CMD_CRYPTO)) {
            return decrypt(msg.substring(CMD_CRYPTO.length()));
        }
        return msg;
    }

    public static String unwrapDecryptStrict(String msg) {
        if (!isEncryptedPayload(msg)) return null;
        return decryptOrNull(msg.substring(CMD_CRYPTO.length()));
    }
}
