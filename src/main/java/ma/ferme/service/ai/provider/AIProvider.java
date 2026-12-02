package ma.ferme.service.ai.provider;

import ma.ferme.model.ai.AIRequest;
import ma.ferme.model.ai.AIResponse;

/**
 * Contrat d'un fournisseur de modèle IA (OpenRouter aujourd'hui, autre demain).
 * Appel bloquant : à lancer depuis un Task&lt;&gt; JavaFX, jamais sur le thread UI.
 * [Contrat J1] - ne pas modifier sans prévenir Yassir.
 *
 * @author Yassir
 * @version 1.0
 */
public interface AIProvider {

    /** Nom lisible du fournisseur (ex. "OpenRouter"). */
    String getName();

    /**
     * Envoie la conversation au modèle et retourne sa réponse.
     *
     * @param request la conversation, les outils disponibles et les paramètres
     * @return la réponse du modèle
     * @throws AIProviderException en cas d'erreur réseau, HTTP ou de réponse invalide
     */
    AIResponse chat(AIRequest request) throws AIProviderException;
}