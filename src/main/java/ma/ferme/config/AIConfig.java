package ma.ferme.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Configuration de l'Agent IA : parametres OpenRouter et connexion JDBC en
 * lecture seule.
 * <p>
 * Les valeurs sont lues dans le meme fichier {@code config.properties} que
 * {@link DatabaseConnection} (option {@code -Dferme.config=...} respectee).
 * <p>
 * La cle OpenRouter est lue d'abord dans la variable d'environnement
 * {@code OPENROUTER_API_KEY}, puis dans {@code ai.openrouter.api-key} du
 * {@code config.properties} local. Elle ne doit jamais etre poussee sur GitHub.
 *
 * @author Yassir
 * @version 1.0
 */
public final class AIConfig {

    private static final String DEFAULT_CONFIG = "config.properties";
    private static final String API_KEY_ENV = "OPENROUTER_API_KEY";
    private static Properties props;

    private AIConfig() {
    }

    // ---------- OpenRouter ----------

    /**
     * Retourne la cle API OpenRouter : variable d'environnement
     * {@code OPENROUTER_API_KEY} en priorite, sinon {@code ai.openrouter.api-key}
     * du fichier local.
     *
     * @return la cle API, ou une chaine vide si absente
     */
    public static String getApiKey() {
        String env = System.getenv(API_KEY_ENV);
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        return get("ai.openrouter.api-key", "");
    }

    /** @return l'URL de base de l'API OpenRouter */
    public static String getBaseUrl() {
        return get("ai.openrouter.base-url", "https://openrouter.ai/api/v1");
    }

    /** @return l'identifiant du modele utilise */
    public static String getModel() {
        return get("ai.openrouter.model", "baidu/ernie-5.5-flash-preview:free");
    }

    /** @return le delai maximal d'un appel HTTP, en secondes */
    public static int getTimeoutSeconds() {
        return getInt("ai.openrouter.timeout-seconds", 60);
    }

    /** @return le nombre maximal de tokens generes par reponse */
    public static int getMaxTokens() {
        return getInt("ai.openrouter.max-tokens", 1024);
    }

    /** @return le nombre maximal de tours outil/modele pour une question */
    public static int getMaxToolIterations() {
        return getInt("ai.max-tool-iterations", 5);
    }

    /** @return {@code true} si une cle API est renseignee */
    public static boolean isConfigured() {
        return !getApiKey().isEmpty();
    }

    // ---------- Base de donnees en lecture seule ----------

    /**
     * Ouvre une connexion PostgreSQL avec l'utilisateur en lecture seule
     * ({@code db.readonly.*}). L'appelant doit la fermer.
     *
     * @return une connexion JDBC en lecture seule
     * @throws SQLException si la configuration est incomplete ou la connexion echoue
     */
    public static Connection getReadOnlyConnection() throws SQLException {
        String url = get("db.readonly.url", "");
        String user = get("db.readonly.user", "");
        if (url.isEmpty() || user.isEmpty()) {
            throw new SQLException("db.readonly.url / db.readonly.user manquants dans config.properties");
        }
        Connection c = DriverManager.getConnection(url, user, get("db.readonly.password", ""));
        c.setReadOnly(true);
        return c;
    }

    // ---------- Lecture du fichier ----------

    private static String get(String key, String def) {
        String v = load().getProperty(key);
        return (v == null || v.isBlank()) ? def : v.trim();
    }

    private static int getInt(String key, int def) {
        try {
            return Integer.parseInt(get(key, String.valueOf(def)));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static synchronized Properties load() {
        if (props != null) {
            return props;
        }
        Path file = Path.of(System.getProperty("ferme.config", DEFAULT_CONFIG));
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            p.load(in);
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Fichier de configuration introuvable : " + file.toAbsolutePath()
                    + " (copier config.properties.example en config.properties)", e);
        }
        props = p;
        return props;
    }
}