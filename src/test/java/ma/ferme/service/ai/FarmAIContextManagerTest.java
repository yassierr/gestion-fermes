package ma.ferme.service.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ma.ferme.model.ai.AIMessage;

/**
 * Tests de {@link FarmAIContextManager} : historique, limite et réinitialisation.
 * Aucun test n'a besoin de PostgreSQL ni d'Internet.
 */
class FarmAIContextManagerTest {

    @Test
    @DisplayName("un nouvel historique est vide")
    void videAuDepart() {
        FarmAIContextManager contexte = new FarmAIContextManager();

        assertTrue(contexte.estVide());
        assertEquals(0, contexte.taille());
        assertTrue(contexte.getMessages().isEmpty());
    }

    @Test
    @DisplayName("ajouterEchange : la question puis la réponse, dans l'ordre")
    void ajouterEchange() {
        FarmAIContextManager contexte = new FarmAIContextManager();

        contexte.ajouterEchange("Quel est le stock total ?", "Le stock total est de 42 850 kg.");

        List<AIMessage> messages = contexte.getMessages();
        assertEquals(2, messages.size());
        assertEquals(AIMessage.Role.USER, messages.get(0).getRole());
        assertEquals("Quel est le stock total ?", messages.get(0).getContent());
        assertEquals(AIMessage.Role.ASSISTANT, messages.get(1).getRole());
        assertEquals("Le stock total est de 42 850 kg.", messages.get(1).getContent());
        assertFalse(contexte.estVide());
    }

    @Test
    @DisplayName("plusieurs échanges restent dans l'ordre chronologique")
    void ordreChronologique() {
        FarmAIContextManager contexte = new FarmAIContextManager();

        contexte.ajouterEchange("Q1", "R1");
        contexte.ajouterEchange("Q2", "R2");

        List<AIMessage> messages = contexte.getMessages();
        assertEquals(List.of("Q1", "R1", "Q2", "R2"),
                messages.stream().map(AIMessage::getContent).toList());
    }

    @Test
    @DisplayName("getMessages retourne une copie non modifiable")
    void copieNonModifiable() {
        FarmAIContextManager contexte = new FarmAIContextManager();
        contexte.ajouterEchange("Q1", "R1");

        List<AIMessage> copie = contexte.getMessages();

        assertThrows(UnsupportedOperationException.class, () -> copie.add(AIMessage.user("intrus")));
        contexte.ajouterEchange("Q2", "R2");
        assertEquals(2, copie.size(), "la copie déjà retournée ne doit pas changer");
        assertEquals(4, contexte.taille());
    }

    @Test
    @DisplayName("la limite oublie les plus anciens échanges et garde une question en premier")
    void limiteParEchanges() {
        FarmAIContextManager contexte = new FarmAIContextManager(4);

        contexte.ajouterEchange("Q1", "R1");
        contexte.ajouterEchange("Q2", "R2");
        contexte.ajouterEchange("Q3", "R3");

        assertEquals(List.of("Q2", "R2", "Q3", "R3"),
                contexte.getMessages().stream().map(AIMessage::getContent).toList());
    }

    @Test
    @DisplayName("limite impaire : jamais de réponse orpheline en tête de l'historique")
    void limiteImpaire() {
        FarmAIContextManager contexte = new FarmAIContextManager(5);

        contexte.ajouterEchange("Q1", "R1");
        contexte.ajouterEchange("Q2", "R2");
        contexte.ajouterEchange("Q3", "R3");

        List<AIMessage> messages = contexte.getMessages();
        assertTrue(messages.size() <= 5);
        assertEquals(AIMessage.Role.USER, messages.get(0).getRole());
        assertEquals("Q2", messages.get(0).getContent());
        assertEquals("R3", messages.get(messages.size() - 1).getContent());
    }

    @Test
    @DisplayName("la limite par défaut est respectée")
    void limiteParDefaut() {
        FarmAIContextManager contexte = new FarmAIContextManager();

        for (int i = 1; i <= 50; i++) {
            contexte.ajouterEchange("Q" + i, "R" + i);
        }

        assertEquals(FarmAIContextManager.DEFAULT_MAX_MESSAGES, contexte.taille());
        assertEquals("Q41", contexte.getMessages().get(0).getContent());
        assertEquals("R50", contexte.getMessages().get(contexte.taille() - 1).getContent());
    }

    @Test
    @DisplayName("reinitialiser efface tout l'historique")
    void reinitialiser() {
        FarmAIContextManager contexte = new FarmAIContextManager();
        contexte.ajouterEchange("Q1", "R1");

        contexte.reinitialiser();

        assertTrue(contexte.estVide());
        assertTrue(contexte.getMessages().isEmpty());
        contexte.ajouterEchange("Q2", "R2"); // on peut recommencer
        assertEquals(2, contexte.taille());
    }

    @Test
    @DisplayName("ajouterEchange refuse une question ou une réponse vide")
    void refuseEchangeInvalide() {
        FarmAIContextManager contexte = new FarmAIContextManager();

        assertThrows(IllegalArgumentException.class, () -> contexte.ajouterEchange(null, "R"));
        assertThrows(IllegalArgumentException.class, () -> contexte.ajouterEchange("  ", "R"));
        assertThrows(IllegalArgumentException.class, () -> contexte.ajouterEchange("Q", null));
        assertThrows(IllegalArgumentException.class, () -> contexte.ajouterEchange("Q", ""));
        assertTrue(contexte.estVide(), "un échange refusé ne doit rien laisser dans l'historique");
    }

    @Test
    @DisplayName("la limite doit permettre au moins un échange")
    void limiteTropPetite() {
        assertThrows(IllegalArgumentException.class, () -> new FarmAIContextManager(1));
        assertThrows(IllegalArgumentException.class, () -> new FarmAIContextManager(0));
        assertThrows(IllegalArgumentException.class, () -> new FarmAIContextManager(-3));
        assertTrue(new FarmAIContextManager(2).estVide()); // la plus petite limite valide
    }
}
