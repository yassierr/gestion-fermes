package ma.ferme.service.ai;

import ma.ferme.model.ai.AIUsage;

/**
 * Suit la consommation de tokens de l'assistant FarmAI pendant la session.
 * <p>
 * Chaque appel au modèle est enregistré avec {@link #enregistrer(AIUsage)}, qui
 * correspond à un {@code Consumer<AIUsage>} : {@code FarmAIAgentService} le reçoit
 * sous la forme {@code usageManager::enregistrer}.
 * <p>
 * Une limite de tokens peut être fixée (0 = sans limite). Elle ne bloque rien
 * elle-même : elle permet à l'interface d'afficher un avertissement
 * ({@link #isProcheDeLaLimite()}) ou de refuser une nouvelle question
 * ({@link #isLimiteAtteinte()}).
 *
 * @author Yassir Hikou
 * @version 1.0
 */
public class FarmAIUsageManager {

    /** Part de la limite à partir de laquelle on considère qu'on s'en approche (80 %). */
    public static final double SEUIL_ALERTE = 0.8;

    private final long limiteTokens;
    private long tokensPrompt;
    private long tokensCompletion;
    private long tokensTotal;
    private int nombreAppels;

    /** Crée un suivi sans limite de tokens. */
    public FarmAIUsageManager() {
        this(0);
    }

    /**
     * Crée un suivi avec une limite de tokens pour la session.
     *
     * @param limiteTokens limite totale de tokens, ou 0 pour ne pas en fixer
     * @throws IllegalArgumentException si la limite est négative
     */
    public FarmAIUsageManager(long limiteTokens) {
        if (limiteTokens < 0) {
            throw new IllegalArgumentException("La limite de tokens ne peut pas être négative.");
        }
        this.limiteTokens = limiteTokens;
    }

    /**
     * Ajoute la consommation d'un appel au modèle. Un {@code null} est ignoré.
     *
     * @param usage la consommation retournée par le fournisseur
     */
    public synchronized void enregistrer(AIUsage usage) {
        if (usage == null) {
            return;
        }
        tokensPrompt += Math.max(0, usage.getPromptTokens());
        tokensCompletion += Math.max(0, usage.getCompletionTokens());
        tokensTotal += Math.max(0, usage.getTotalTokens());
        nombreAppels++;
    }

    /** Remet tous les compteurs à zéro (nouvelle session). */
    public synchronized void reinitialiser() {
        tokensPrompt = 0;
        tokensCompletion = 0;
        tokensTotal = 0;
        nombreAppels = 0;
    }

    /** @return le nombre de tokens envoyés au modèle (questions, historique, résultats d'outils) */
    public synchronized long getTokensPrompt() {
        return tokensPrompt;
    }

    /** @return le nombre de tokens générés par le modèle */
    public synchronized long getTokensCompletion() {
        return tokensCompletion;
    }

    /** @return le nombre total de tokens consommés */
    public synchronized long getTokensTotal() {
        return tokensTotal;
    }

    /** @return le nombre d'appels au modèle enregistrés */
    public synchronized int getNombreAppels() {
        return nombreAppels;
    }

    /** @return la limite de tokens de la session, ou 0 si aucune */
    public long getLimiteTokens() {
        return limiteTokens;
    }

    /** @return {@code true} si une limite est fixée et que la consommation l'a atteinte ou dépassée */
    public synchronized boolean isLimiteAtteinte() {
        return limiteTokens > 0 && tokensTotal >= limiteTokens;
    }

    /**
     * @return {@code true} si une limite est fixée, que 80 % au moins en sont consommés
     *         et qu'elle n'est pas encore atteinte
     */
    public synchronized boolean isProcheDeLaLimite() {
        return limiteTokens > 0 && !isLimiteAtteinte() && tokensTotal >= limiteTokens * SEUIL_ALERTE;
    }

    /** @return le pourcentage de la limite consommé (0 à 100), ou 0 si aucune limite */
    public synchronized int getPourcentageUtilise() {
        if (limiteTokens == 0) {
            return 0;
        }
        return (int) Math.min(100, tokensTotal * 100 / limiteTokens);
    }
}