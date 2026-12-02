package ma.ferme.model.ai;

import java.util.Collections;
import java.util.List;

/**
 * Message d'une conversation avec le modèle IA.
 * Utiliser les méthodes statiques : system(), user(), assistant(), tool().
 * [Contrat J1] - ne pas modifier sans prévenir Yassir.
 *
 * @author Yassir
 * @version 1.0
 */
public class AIMessage {

    public enum Role { SYSTEM, USER, ASSISTANT, TOOL }

    private final Role role;
    private final String content;
    private final List<AIToolCall> toolCalls; // uniquement pour ASSISTANT
    private final String toolCallId;          // uniquement pour TOOL

    private AIMessage(Role role, String content, List<AIToolCall> toolCalls, String toolCallId) {
        this.role = role;
        this.content = content;
        this.toolCalls = toolCalls == null ? Collections.emptyList() : toolCalls;
        this.toolCallId = toolCallId;
    }

    public static AIMessage system(String content) {
        return new AIMessage(Role.SYSTEM, content, null, null);
    }

    public static AIMessage user(String content) {
        return new AIMessage(Role.USER, content, null, null);
    }

    /** Réponse texte de l'assistant. */
    public static AIMessage assistant(String content) {
        return new AIMessage(Role.ASSISTANT, content, null, null);
    }

    /** Message de l'assistant qui demande un ou plusieurs appels d'outils. */
    public static AIMessage assistant(String content, List<AIToolCall> toolCalls) {
        return new AIMessage(Role.ASSISTANT, content, toolCalls, null);
    }

    /** Résultat d'un outil (JSON sous forme de String) renvoyé au modèle. */
    public static AIMessage tool(String toolCallId, String resultJson) {
        return new AIMessage(Role.TOOL, resultJson, null, toolCallId);
    }

    public Role getRole() { return role; }
    public String getContent() { return content; }
    public List<AIToolCall> getToolCalls() { return toolCalls; }
    public String getToolCallId() { return toolCallId; }

    public boolean hasToolCalls() { return !toolCalls.isEmpty(); }

    @Override
    public String toString() {
        return "AIMessage{" + role + ", toolCalls=" + toolCalls.size() + "}";
    }
}