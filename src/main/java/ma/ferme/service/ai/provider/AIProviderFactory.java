package ma.ferme.service.ai.provider;

import ma.ferme.config.AIConfig;

/**
 * Instancie le fournisseur IA actif. Aujourd'hui : OpenRouter. Pour changer de
 * fournisseur plus tard, il suffira de modifier cette classe : le reste de
 * l'application ne dépend que de {@link AIProvider}.
 *
 * @author Yassir Hikou
 * @version 1.0
 */
public final class AIProviderFactory {

    private AIProviderFactory() {
    }

    /**
     * Crée le fournisseur IA configuré.
     *
     * @return le fournisseur prêt à l'emploi
     * @throws AIProviderException si la configuration est absente ou si la clé API n'est pas renseignée
     */
    public static AIProvider create() throws AIProviderException {
        try {
            if (!AIConfig.isConfigured()) {
                throw new AIProviderException("L'assistant IA n'est pas configuré : définissez la variable "
                        + "d'environnement OPENROUTER_API_KEY ou ai.openrouter.api-key dans config.properties.");
            }
            return new OpenRouterProvider();
        } catch (IllegalStateException e) {
            // config.properties introuvable (voir AIConfig)
            throw new AIProviderException(e.getMessage(), e);
        }
    }
}
