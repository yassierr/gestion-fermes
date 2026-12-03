package ma.ferme.service.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import ma.ferme.model.ai.AIMessage;

/**
 * Historique de la conversation entre l'administrateur et FarmAI pendant la session.
 * <p>
 * On ne garde que les échanges « question de l'utilisateur / réponse finale de l'assistant ».
 * Les appels d'outils et leurs résultats bruts ne sont pas conservés : ils servent à répondre à
 * une question, puis seraient du bruit coûteux en tokens pour les questions suivantes.
 * </p>
 * <p>
 * L'historique est borné ({@link #DEFAULT_MAX_MESSAGES} par défaut) : les plus anciens messages
 * sont oubliés en premier, par échanges complets, pour que l'historique commence toujours par une
 * question. La classe est thread-safe : l'agent travaille dans un {@code Task} JavaFX pendant que
 * l'interface peut demander une réinitialisation.
 * </p>
 */
public class FarmAIContextManager {

    /** Nombre maximal de messages conservés par défaut (10 échanges). */
    public static final int DEFAULT_MAX_MESSAGES = 20;

    private final int maxMessages;
    private final List<AIMessage> messages = new ArrayList<>();

    /** Crée un gestionnaire avec la limite par défaut. */
    public FarmAIContextManager() {
        this(DEFAULT_MAX_MESSAGES);
    }

    /**
     * Crée un gestionnaire avec une limite donnée.
     *
     * @param maxMessages nombre maximal de messages conservés (au moins 2 : une question et sa réponse)
     * @throws IllegalArgumentException si la limite est inférieure à 2
     */
    public FarmAIContextManager(int maxMessages) {
        if (maxMessages < 2) {
            throw new IllegalArgumentException("La limite doit permettre au moins un échange (2 messages).");
        }
        this.maxMessages = maxMessages;
    }

    /**
     * Ajoute un échange complet à l'historique. Les deux messages sont ajoutés ensemble : une question
     * sans réponse (erreur réseau, par exemple) ne doit jamais rester dans l'historique.
     *
     * @param question la question de l'utilisateur
     * @param reponse  la réponse finale de l'assistant
     * @throws IllegalArgumentException si la question ou la réponse est vide
     */
    public synchronized void ajouterEchange(String question, String reponse) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("La question est obligatoire.");
        }
        if (reponse == null || reponse.isBlank()) {
            throw new IllegalArgumentException("La réponse est obligatoire.");
        }
        messages.add(AIMessage.user(question));
        messages.add(AIMessage.assistant(reponse));
        limiter();
    }

    /**
     * Retourne une copie de l'historique, du plus ancien au plus récent.
     *
     * @return une liste non modifiable (vide s'il n'y a pas encore d'échange)
     */
    public synchronized List<AIMessage> getMessages() {
        return Collections.unmodifiableList(new ArrayList<>(messages));
    }

    /**
     * Efface tout l'historique (bouton « Nouvelle conversation »).
     */
    public synchronized void reinitialiser() {
        messages.clear();
    }

    /**
     * Nombre de messages conservés.
     *
     * @return le nombre de messages
     */
    public synchronized int taille() {
        return messages.size();
    }

    /**
     * Indique si l'historique est vide.
     *
     * @return {@code true} s'il n'y a aucun message
     */
    public synchronized boolean estVide() {
        return messages.isEmpty();
    }

    /** Oublie les plus anciens échanges tant que la limite est dépassée. */
    private void limiter() {
        while (messages.size() > maxMessages) {
            messages.remove(0);
        }
        // Si la limite est impaire, on peut avoir coupé entre une question et sa réponse :
        // l'historique doit toujours commencer par une question.
        while (!messages.isEmpty() && messages.get(0).getRole() != AIMessage.Role.USER) {
            messages.remove(0);
        }
    }
}
