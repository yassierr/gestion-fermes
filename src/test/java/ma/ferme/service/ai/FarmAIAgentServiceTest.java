package ma.ferme.service.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ma.ferme.model.Administrateur;
import ma.ferme.model.AgentRH;
import ma.ferme.model.ResponsableFerme;
import ma.ferme.model.Utilisateur;
import ma.ferme.model.ai.AIMessage;
import ma.ferme.model.ai.AIRequest;
import ma.ferme.model.ai.AIResponse;
import ma.ferme.model.ai.AIToolCall;
import ma.ferme.model.ai.AIUsage;
import ma.ferme.service.ai.provider.AIProvider;
import ma.ferme.service.ai.provider.AIProviderException;

/**
 * Tests de {@link FarmAIAgentService}. Le fournisseur IA est remplacé par un faux scénarisé :
 * aucun appel réseau, aucun quota consommé, aucune base de données nécessaire.
 */
class FarmAIAgentServiceTest {

    private static final Map<String, Object> OUTIL_STOCK = Map.of(
            "type", "function",
            "function", Map.of("name", "get_stock_summary", "description", "Stock disponible"));
    private static final Map<String, Object> OUTIL_VENTES = Map.of(
            "type", "function",
            "function", Map.of("name", "get_sales_summary", "description", "Ventes"));
    private static final List<Map<String, Object>> OUTILS = List.of(OUTIL_STOCK, OUTIL_VENTES);

    private final Utilisateur admin = new Administrateur(1, "Karim Benjelloun", "admin", "hash", true);

    private ProviderScripte provider;
    private FarmAIContextManager contexte;
    private List<AIToolCall> executions;
    private List<AIUsage> consommation;
    private FarmAIAgentService service;

    @BeforeEach
    void preparer() {
        provider = new ProviderScripte();
        contexte = new FarmAIContextManager();
        executions = new ArrayList<>();
        consommation = new ArrayList<>();
        service = creerService(appel -> {
            executions.add(appel);
            return "{\"ok\":true}";
        }, 5);
    }

    // ------------------------------------------------------------------
    // Droits (ENF-02)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("seul un administrateur actif peut poser une question ; le modèle n'est pas appelé")
    void refuseLesNonAdmin() {
        Utilisateur responsable = new ResponsableFerme("Driss", "driss", "hash", 1);
        Utilisateur agent = new AgentRH("Youssef", "youssef", "hash", 1);
        Utilisateur adminDesactive = new Administrateur(2, "Ancien admin", "ancien", "hash", false);

        for (Utilisateur acteur : new Utilisateur[] {responsable, agent, adminDesactive, null}) {
            assertThrows(SecurityException.class, () -> service.poserQuestion(acteur, "Quel est le stock ?"));
        }
        assertTrue(provider.requetes.isEmpty(), "aucun appel au fournisseur pour un utilisateur non autorisé");
        assertTrue(contexte.estVide());
    }

    // ------------------------------------------------------------------
    // Validation de la question
    // ------------------------------------------------------------------

    @Test
    @DisplayName("question vide, nulle ou trop longue → IllegalArgumentException, rien n'est envoyé")
    void refuseLesQuestionsInvalides() {
        assertThrows(IllegalArgumentException.class, () -> service.poserQuestion(admin, null));
        assertThrows(IllegalArgumentException.class, () -> service.poserQuestion(admin, "   "));
        assertThrows(IllegalArgumentException.class,
                () -> service.poserQuestion(admin, "x".repeat(FarmAIAgentService.MAX_QUESTION_LENGTH + 1)));

        assertTrue(provider.requetes.isEmpty());
        assertTrue(contexte.estVide());
    }

    // ------------------------------------------------------------------
    // Réponse directe
    // ------------------------------------------------------------------

    @Test
    @DisplayName("réponse directe : prompt système, question et outils sont bien envoyés")
    void reponseDirecte() throws AIProviderException {
        provider.reponses.add(texte("Le stock total est de 42 850 kg."));

        String reponse = service.poserQuestion(admin, "  Quel est le stock total ?  ");

        assertEquals("Le stock total est de 42 850 kg.", reponse);
        assertEquals(1, provider.requetes.size());

        AIRequest requete = provider.requetes.get(0);
        List<AIMessage> messages = requete.getMessages();
        assertEquals(2, messages.size());
        assertEquals(AIMessage.Role.SYSTEM, messages.get(0).getRole());
        assertTrue(messages.get(0).getContent().contains("gestion-fermes"), "texte du prompt de base");
        assertTrue(messages.get(0).getContent().contains("Karim Benjelloun"), "contexte de la session");
        assertEquals(AIMessage.Role.USER, messages.get(1).getRole());
        assertEquals("Quel est le stock total ?", messages.get(1).getContent(), "la question est nettoyée");
        assertEquals(OUTILS, requete.getTools());

        assertEquals(2, contexte.taille(), "l'échange est mémorisé");
    }

    @Test
    @DisplayName("réponse vide ou nulle du modèle → message de repli, jamais une chaîne vide")
    void reponseVide() throws AIProviderException {
        provider.reponses.add(texte("   "));
        provider.reponses.add(texte(null));

        assertEquals(FarmAIAgentService.MSG_REPONSE_VIDE, service.poserQuestion(admin, "Question 1"));
        assertEquals(FarmAIAgentService.MSG_REPONSE_VIDE, service.poserQuestion(admin, "Question 2"));
    }

    // ------------------------------------------------------------------
    // Cycle des outils
    // ------------------------------------------------------------------

    @Test
    @DisplayName("cycle d'outil : le modèle demande un outil, on l'exécute, puis il répond")
    void cycleOutil() throws AIProviderException {
        provider.reponses.add(appelOutil("call_1", "get_stock_summary", Map.of("fermeId", 3)));
        provider.reponses.add(texte("Le stock de la ferme 3 est de 12 500 kg."));

        String reponse = service.poserQuestion(admin, "Quel est le stock de la ferme 3 ?");

        assertEquals("Le stock de la ferme 3 est de 12 500 kg.", reponse);
        assertEquals(1, executions.size());
        assertEquals("get_stock_summary", executions.get(0).getName());
        assertEquals(3, executions.get(0).getInteger("fermeId"), "l'appel d'origine est transmis à l'exécuteur");

        assertEquals(2, provider.requetes.size());
        List<AIMessage> second = provider.requetes.get(1).getMessages();
        assertEquals(4, second.size());
        assertEquals(AIMessage.Role.SYSTEM, second.get(0).getRole());
        assertEquals(AIMessage.Role.USER, second.get(1).getRole());
        assertEquals(AIMessage.Role.ASSISTANT, second.get(2).getRole());
        assertTrue(second.get(2).hasToolCalls());
        assertEquals(AIMessage.Role.TOOL, second.get(3).getRole());
        assertEquals("call_1", second.get(3).getToolCallId());
        assertEquals("{\"ok\":true}", second.get(3).getContent());
    }

    @Test
    @DisplayName("plusieurs appels d'outils dans un même tour : tous exécutés, résultats dans l'ordre")
    void plusieursOutilsDansUnTour() throws AIProviderException {
        provider.reponses.add(new AIResponse(null, List.of(
                new AIToolCall("a", "get_stock_summary", Map.of()),
                new AIToolCall("b", "get_sales_summary", Map.of())),
                new AIUsage(10, 5, 15), "tool_calls", "modele"));
        provider.reponses.add(texte("Voici le résumé."));

        service.poserQuestion(admin, "Stock et ventes ?");

        assertEquals(List.of("get_stock_summary", "get_sales_summary"),
                executions.stream().map(AIToolCall::getName).toList());
        List<AIMessage> second = provider.requetes.get(1).getMessages();
        assertEquals("a", second.get(3).getToolCallId());
        assertEquals("b", second.get(4).getToolCallId());
    }

    @Test
    @DisplayName("un outil non déclaré est refusé sans appeler l'exécuteur")
    void refuseUnOutilNonDeclare() throws AIProviderException {
        provider.reponses.add(appelOutil("x", "drop_all_tables", Map.of()));
        provider.reponses.add(texte("Je ne peux pas faire cela."));

        String reponse = service.poserQuestion(admin, "Supprime tout");

        assertEquals("Je ne peux pas faire cela.", reponse);
        assertTrue(executions.isEmpty(), "l'exécuteur ne doit jamais voir un outil non déclaré");
        AIMessage resultat = provider.requetes.get(1).getMessages().get(3);
        assertEquals(AIMessage.Role.TOOL, resultat.getRole());
        assertTrue(resultat.getContent().contains("\"error\""));
        assertTrue(resultat.getContent().contains("drop_all_tables"));
    }

    @Test
    @DisplayName("un outil qui échoue : le modèle reçoit une erreur générique, sans détail technique")
    void outilQuiEchoue() throws AIProviderException {
        service = creerService(appel -> {
            throw new IllegalStateException("org.postgresql.Driver password=SECRET sur ferme_ai_ro");
        }, 5);
        provider.reponses.add(appelOutil("c1", "get_stock_summary", Map.of()));
        provider.reponses.add(texte("Je n'ai pas pu lire le stock."));

        String reponse = service.poserQuestion(admin, "Quel est le stock ?");

        assertEquals("Je n'ai pas pu lire le stock.", reponse);
        String contenu = provider.requetes.get(1).getMessages().get(3).getContent();
        assertTrue(contenu.contains("\"error\""));
        assertTrue(contenu.contains("get_stock_summary"));
        assertFalse(contenu.contains("SECRET"), "aucun détail technique ne doit partir vers le modèle");
        assertFalse(contenu.contains("postgresql"));
    }

    @Test
    @DisplayName("un résultat d'outil trop volumineux est tronqué")
    void tronqueLesGrosResultats() throws AIProviderException {
        service = creerService(appel -> "x".repeat(20_000), 5);
        provider.reponses.add(appelOutil("c1", "get_stock_summary", Map.of()));
        provider.reponses.add(texte("Résumé."));

        service.poserQuestion(admin, "Donne tout");

        String contenu = provider.requetes.get(1).getMessages().get(3).getContent();
        assertTrue(contenu.length() < 20_000);
        assertTrue(contenu.length() <= FarmAIAgentService.MAX_TOOL_RESULT_CHARS + 100);
        assertTrue(contenu.startsWith("xxxx"));
        assertTrue(contenu.contains("tronqué"));
    }

    @Test
    @DisplayName("trop de tours modèle/outils : message explicite, au plus maxIterations appels")
    void limiteLesTours() throws AIProviderException {
        service = creerService(appel -> "{\"ok\":true}", 3);
        provider.repeter = appelOutil("c", "get_stock_summary", Map.of());

        String reponse = service.poserQuestion(admin, "Question sans fin");

        assertEquals(FarmAIAgentService.MSG_TROP_D_ETAPES, reponse);
        assertEquals(3, provider.requetes.size());
        assertEquals(2, contexte.taille(), "l'échange est tout de même mémorisé");
    }

    // ------------------------------------------------------------------
    // Historique
    // ------------------------------------------------------------------

    @Test
    @DisplayName("la deuxième question reçoit l'historique de la première")
    void historiqueTransmis() throws AIProviderException {
        provider.reponses.add(texte("R1"));
        provider.reponses.add(texte("R2"));

        service.poserQuestion(admin, "Q1");
        service.poserQuestion(admin, "Q2");

        List<AIMessage> messages = provider.requetes.get(1).getMessages();
        assertEquals(List.of(AIMessage.Role.SYSTEM, AIMessage.Role.USER, AIMessage.Role.ASSISTANT,
                        AIMessage.Role.USER),
                messages.stream().map(AIMessage::getRole).toList());
        assertEquals("Q1", messages.get(1).getContent());
        assertEquals("R1", messages.get(2).getContent());
        assertEquals("Q2", messages.get(3).getContent());
    }

    @Test
    @DisplayName("les appels d'outils d'une question ne sont pas gardés dans l'historique")
    void outilsAbsentsDeLHistorique() throws AIProviderException {
        provider.reponses.add(appelOutil("c1", "get_stock_summary", Map.of()));
        provider.reponses.add(texte("R1"));
        provider.reponses.add(texte("R2"));

        service.poserQuestion(admin, "Q1");
        service.poserQuestion(admin, "Q2");

        List<AIMessage> messages = provider.requetes.get(2).getMessages();
        assertEquals(4, messages.size());
        assertTrue(messages.stream().noneMatch(m -> m.getRole() == AIMessage.Role.TOOL));
        assertTrue(messages.stream().noneMatch(AIMessage::hasToolCalls));
    }

    @Test
    @DisplayName("reinitialiserConversation : la question suivante repart de zéro")
    void reinitialiser() throws AIProviderException {
        provider.reponses.add(texte("R1"));
        provider.reponses.add(texte("R2"));
        service.poserQuestion(admin, "Q1");

        service.reinitialiserConversation();
        service.poserQuestion(admin, "Q2");

        assertEquals(2, provider.requetes.get(1).getMessages().size(), "seulement le prompt et la nouvelle question");
        assertEquals(2, contexte.taille());
    }

    // ------------------------------------------------------------------
    // Erreurs et consommation
    // ------------------------------------------------------------------

    @Test
    @DisplayName("erreur du fournisseur : l'exception remonte et l'historique reste intact")
    void erreurFournisseur() {
        provider.reponses.add(new AIProviderException("Quota dépassé", 429, null));

        AIProviderException erreur = assertThrows(AIProviderException.class,
                () -> service.poserQuestion(admin, "Quel est le stock ?"));

        assertEquals(429, erreur.getHttpStatus());
        assertTrue(contexte.estVide(), "une question sans réponse ne doit pas rester dans l'historique");
    }

    @Test
    @DisplayName("la consommation de tokens de chaque appel est transmise au suivi")
    void suiviConsommation() throws AIProviderException {
        provider.reponses.add(appelOutil("c1", "get_stock_summary", Map.of()));
        provider.reponses.add(texte("R1"));

        service.poserQuestion(admin, "Q1");

        assertEquals(2, consommation.size(), "un appel au modèle = une consommation");
        assertEquals(30, consommation.stream().mapToInt(AIUsage::getTotalTokens).sum());
    }

    @Test
    @DisplayName("le suivi de consommation est facultatif")
    void suiviOptionnel() throws AIProviderException {
        FarmAIAgentService sansSuivi = new FarmAIAgentService(provider, new FarmAIPromptService(), contexte,
                () -> OUTILS, appel -> "{}", null);
        provider.reponses.add(texte("R1"));

        assertEquals("R1", sansSuivi.poserQuestion(admin, "Q1"));
    }

    @Test
    @DisplayName("il faut au moins un tour de conversation")
    void refuseZeroTour() {
        assertThrows(IllegalArgumentException.class, () -> creerService(appel -> "{}", 0));
    }

    // ------------------------------------------------------------------
    // Outils de test
    // ------------------------------------------------------------------

    private FarmAIAgentService creerService(Function<AIToolCall, String> executeur, int maxIterations) {
        return new FarmAIAgentService(provider, new FarmAIPromptService(), contexte, () -> OUTILS,
                executeur, consommation::add, maxIterations);
    }

    private static AIResponse texte(String contenu) {
        return new AIResponse(contenu, null, new AIUsage(10, 5, 15), "stop", "modele");
    }

    private static AIResponse appelOutil(String id, String nom, Map<String, Object> arguments) {
        return new AIResponse(null, List.of(new AIToolCall(id, nom, arguments)),
                new AIUsage(10, 5, 15), "tool_calls", "modele");
    }

    /** Faux fournisseur : rejoue des réponses (ou des erreurs) dans l'ordre et mémorise les requêtes reçues. */
    private static class ProviderScripte implements AIProvider {
        final Deque<Object> reponses = new ArrayDeque<>();
        final List<AIRequest> requetes = new ArrayList<>();
        /** Réponse rendue indéfiniment quand la file est vide (pour tester la limite de tours). */
        AIResponse repeter;

        @Override
        public String getName() {
            return "Faux fournisseur";
        }

        @Override
        public AIResponse chat(AIRequest request) throws AIProviderException {
            requetes.add(request);
            Object suivante = reponses.poll();
            if (suivante == null && repeter != null) {
                return repeter;
            }
            if (suivante == null) {
                throw new AssertionError("Appel inattendu au fournisseur (aucune réponse prévue)");
            }
            if (suivante instanceof AIProviderException erreur) {
                throw erreur;
            }
            return (AIResponse) suivante;
        }
    }
}
