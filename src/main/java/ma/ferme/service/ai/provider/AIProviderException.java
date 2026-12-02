package ma.ferme.service.ai.provider;

/**
 * Erreur lors de l'appel au fournisseur IA (réseau, clé invalide, quota, réponse illisible).
 *
 * @author Yassir
 * @version 1.0
 */
public class AIProviderException extends Exception {

    private final int httpStatus; // 0 si pas d'erreur HTTP

    public AIProviderException(String message) {
        this(message, 0, null);
    }

    public AIProviderException(String message, Throwable cause) {
        this(message, 0, cause);
    }

    public AIProviderException(String message, int httpStatus, Throwable cause) {
        super(message, cause);
        this.httpStatus = httpStatus;
    }

    public int getHttpStatus() { return httpStatus; }
}