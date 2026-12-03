package ma.ferme.service.ai;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import ma.ferme.model.Utilisateur;
import ma.ferme.model.ai.AIMessage;
import ma.ferme.model.ai.AIRequest;
import ma.ferme.model.ai.AIResponse;
import ma.ferme.model.ai.AIToolCall;
import ma.ferme.model.ai.AIUsage;
import ma.ferme.model.enums.RoleUtilisateur;
import ma.ferme.service.ai.provider.AIProvider;
import ma.ferme.service.ai.provider.AIProviderException;

/**
 * Orchestre une conversation avec FarmAI : c'est le cœur de l'agent IA de l'administrateur.
 * <p>
 * Pour chaque question :
 * </p>
 * <ol>
 *   <li>vérifie que l'utilisateur est un administrateur actif (ENF-02) ;</li>
 *   <li>assemble la conversation : prompt système, historique de la session, question ;</li>
 *   <li>appelle le modèle ; s'il demande des outils, les exécute puis le rappelle avec les résultats,
 *       au plus {@code maxIterations} fois ;</li>
 *   <li>mémorise l'échange (question + réponse finale) et retourne la réponse.</li>
 * </ol>
 * <p>
 * Sécurité (le prompt seul ne protège rien, le code impose les limites) :
 * </p>
 * <ul>
 *   <li>seuls les outils déclarés à ce tour peuvent être exécutés : un nom d'outil inventé par le modèle,
 *       ou injecté par du contenu de la base, est refusé sans appel à l'exécuteur ;</li>
 *   <li>un outil qui échoue ne renvoie jamais son message d'erreur technique au modèle ;</li>
 *   <li>la taille d'un résultat d'outil est bornée, pour protéger le quota de tokens ;</li>
 *   <li>le nombre de tours modèle/outils est borné, pour éviter une boucle sans fin.</li>
 * </ul>
 * <p>
 * Les dépendances d'outils sont passées sous forme de fonctions : {@code FarmAIToolRegistry} fournit les
 * définitions, {@code FarmAIToolExecutor} exécute un {@link AIToolCall}, {@code FarmAIUsageManager}
 * reçoit la consommation. L'appel au modèle est bloquant : à lancer depuis un {@code Task} JavaFX.
 * </p>
 * Erreurs : {@link SecurityException} (pas administrateur), {@link IllegalArgumentException} (question
 * invalide), {@link AIProviderException} (réseau, clé, quota, réponse illisible).
 */
public class FarmAIAgentService {

    private static final Logger LOG = Logger.getLogger(FarmAIAgentService.class.getName());

    /** Nombre maximal de tours modèle/outils par question (même valeur que {@code ai.max-tool-iterations}). */
    public static final int DEFAULT_MAX_ITERATIONS = 5;
    /** Longueur maximale d'une question. */
    static final int MAX_QUESTION_LENGTH = 2000;
    /** Longueur maximale d'un résultat d'outil renvoyé au modèle. */
    static final int MAX_TOOL_RESULT_CHARS = 8000;

    static final String MSG_TROP_D_ETAPES = "Je n'ai pas pu terminer l'analyse : la question demande trop "
            + "d'étapes. Essayez de la reformuler ou de la préciser (par exemple une ferme ou une période).";
    static final String MSG_REPONSE_VIDE = "Je n'ai pas reçu de réponse exploitable du modèle. "
            + "Veuillez reformuler votre question.";

    private final AIProvider provider;
    private final FarmAIPromptService promptService;
    private final FarmAIContextManager contextManager;
    private final Supplier<List<Map<String, Object>>> outils;
    private final Function<AIToolCall, String> executeurOutils;
    private final Consumer<AIUsage> suiviConsommation;
    private final int maxIterations;

    /**
     * Crée l'agent avec le nombre de tours par défaut ({@value #DEFAULT_MAX_ITERATIONS}).
     *
     * @param provider          le fournisseur du modèle (OpenRouter)
     * @param promptService     le service du prompt système
     * @param contextManager    l'historique de la conversation
     * @param outils            fournit les définitions des outils au format OpenAI (FarmAIToolRegistry)
     * @param executeurOutils   exécute un appel d'outil et retourne son résultat en JSON (FarmAIToolExecutor)
     * @param suiviConsommation reçoit la consommation de tokens de chaque appel (FarmAIUsageManager) ;
     *                          peut être {@code null}
     */
    public FarmAIAgentService(AIProvider provider, FarmAIPromptService promptService,
                              FarmAIContextManager contextManager,
                              Supplier<List<Map<String, Object>>> outils,
                              Function<AIToolCall, String> executeurOutils,
                              Consumer<AIUsage> suiviConsommation) {
        this(provider, promptService, contextManager, outils, executeurOutils, suiviConsommation,
                DEFAULT_MAX_ITERATIONS);
    }

    /**
     * Crée l'agent avec un nombre maximal de tours donné (par exemple {@code AIConfig.getMaxToolIterations()}).
     *
     * @param provider          le fournisseur du modèle (OpenRouter)
     * @param promptService     le service du prompt système
     * @param contextManager    l'historique de la conversation
     * @param outils            fournit les définitions des outils au format OpenAI
     * @param executeurOutils   exécute un appel d'outil et retourne son résultat en JSON
     * @param suiviConsommation reçoit la consommation de tokens de chaque appel ; peut être {@code null}
     * @param maxIterations     nombre maximal de tours modèle/outils (au moins 1)
     * @throws IllegalArgumentException si {@code maxIterations} est inférieur à 1
     */
    public FarmAIAgentService(AIProvider provider, FarmAIPromptService promptService,
                              FarmAIContextManager contextManager,
                              Supplier<List<Map<String, Object>>> outils,
                              Function<AIToolCall, String> executeurOutils,
                              Consumer<AIUsage> suiviConsommation, int maxIterations) {
        if (maxIterations < 1) {
            throw new IllegalArgumentException("Il faut au moins un tour de conversation avec le modèle.");
        }
        this.provider = Objects.requireNonNull(provider);
        this.promptService = Objects.requireNonNull(promptService);
        this.contextManager = Objects.requireNonNull(contextManager);
        this.outils = Objects.requireNonNull(outils);
        this.executeurOutils = Objects.requireNonNull(executeurOutils);
        this.suiviConsommation = suiviConsommation == null ? usage -> { } : suiviConsommation;
        this.maxIterations = maxIterations;
    }

    /**
     * Pose une question à FarmAI et retourne sa réponse. Une seule question à la fois (méthode synchronisée).
     *
     * @param acteur   l'utilisateur connecté (doit être un administrateur actif)
     * @param question la question en langage naturel (2000 caractères maximum)
     * @return la réponse finale de l'assistant, toujours non vide
     * @throws SecurityException        si l'acteur n'est pas un administrateur actif
     * @throws IllegalArgumentException si la question est vide ou trop longue
     * @throws AIProviderException      en cas d'erreur réseau, de clé invalide, de quota ou de réponse illisible ;
     *                                  l'historique n'est alors pas modifié
     */
    public synchronized String poserQuestion(Utilisateur acteur, String question) throws AIProviderException {
        exigerAdmin(acteur);
        String questionValide = validerQuestion(question);

        List<Map<String, Object>> definitions = outils.get();
        Set<String> nomsAutorises = nomsDesOutils(definitions);

        List<AIMessage> conversation = new ArrayList<>();
        conversation.add(AIMessage.system(promptService.getSystemPrompt(acteur)));
        conversation.addAll(contextManager.getMessages());
        conversation.add(AIMessage.user(questionValide));

        String reponseFinale = null;
        for (int tour = 0; tour < maxIterations && reponseFinale == null; tour++) {
            AIRequest requete = AIRequest.builder().messages(conversation).tools(definitions).build();
            AIResponse reponse = provider.chat(requete);
            suiviConsommation.accept(reponse.getUsage());

            if (reponse.hasToolCalls()) {
                conversation.add(reponse.toMessage());
                for (AIToolCall appel : reponse.getToolCalls()) {
                    conversation.add(AIMessage.tool(appel.getId(), executer(appel, nomsAutorises)));
                }
            } else {
                reponseFinale = texteOuRepli(reponse.getContent());
            }
        }
        if (reponseFinale == null) {
            reponseFinale = MSG_TROP_D_ETAPES;
        }

        contextManager.ajouterEchange(questionValide, reponseFinale);
        return reponseFinale;
    }

    /** Oublie toute la conversation (bouton « Nouvelle conversation »). Ne bloque pas l'interface. */
    public void reinitialiserConversation() {
        contextManager.reinitialiser();
    }

    // ------------------------------------------------------------------
    // Outils internes
    // ------------------------------------------------------------------

    private static void exigerAdmin(Utilisateur acteur) {
        if (acteur == null || acteur.getRole() != RoleUtilisateur.ADMIN || !acteur.isActif()) {
            throw new SecurityException("L'assistant FarmAI est réservé à l'administrateur.");
        }
    }

    private static String validerQuestion(String question) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("Veuillez saisir une question.");
        }
        String valide = question.trim();
        if (valide.length() > MAX_QUESTION_LENGTH) {
            throw new IllegalArgumentException(
                    "La question ne doit pas dépasser " + MAX_QUESTION_LENGTH + " caractères.");
        }
        return valide;
    }

    /** Noms des outils déclarés : {@code {"type":"function","function":{"name":...}}}. */
    private static Set<String> nomsDesOutils(List<Map<String, Object>> definitions) {
        Set<String> noms = new HashSet<>();
        for (Map<String, Object> definition : definitions) {
            if (definition.get("function") instanceof Map<?, ?> fonction
                    && fonction.get("name") instanceof String nom) {
                noms.add(nom);
            }
        }
        return noms;
    }

    /** Exécute un appel d'outil ; ne lève jamais d'exception : le modèle reçoit un JSON d'erreur. */
    private String executer(AIToolCall appel, Set<String> nomsAutorises) {
        if (appel.getName() == null || !nomsAutorises.contains(appel.getName())) {
            LOG.log(Level.WARNING, "Outil non déclaré demandé par le modèle : {0}", appel.getName());
            return jsonErreur("Outil inconnu ou non autorisé : " + appel.getName());
        }
        try {
            String resultat = executeurOutils.apply(appel);
            return tronquer(resultat == null ? "{}" : resultat);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Échec de l'outil " + appel.getName(), e);
            // Pas de message technique (SQL, chemins...) vers le modèle, donc pas vers l'utilisateur.
            return jsonErreur("L'outil " + appel.getName() + " a échoué. Réessayez ou reformulez la question.");
        }
    }

    private static String tronquer(String resultat) {
        if (resultat.length() <= MAX_TOOL_RESULT_CHARS) {
            return resultat;
        }
        return resultat.substring(0, MAX_TOOL_RESULT_CHARS) + " ... [résultat tronqué : trop volumineux]";
    }

    private static String texteOuRepli(String contenu) {
        return (contenu == null || contenu.isBlank()) ? MSG_REPONSE_VIDE : contenu.strip();
    }

    private static String jsonErreur(String message) {
        String echappe = message.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
        return "{\"error\":\"" + echappe + "\"}";
    }
}
