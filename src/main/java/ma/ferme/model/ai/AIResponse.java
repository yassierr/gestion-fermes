package ma.ferme.model.ai;

import java.util.Collections;
import java.util.List;

/**
 * Réponse du fournisseur IA : soit du texte final, soit des demandes d'outils.
 * [Contrat J1] - ne pas modifier sans prévenir Yassir.
 *
 * @author Yassir
 * @version 1.0
 */
public class AIResponse {

    private final String content;
    private final List<AIToolCall> toolCalls;
    private final AIUsage usage;
    private final String finishReason; // "stop", "tool_calls", "length"...
    private final String model;

    public AIResponse(String content, List<AIToolCall> toolCalls, AIUsage usage,
                      String finishReason, String model) {
        this.content = content;
        this.toolCalls = toolCalls == null ? Collections.emptyList() : toolCalls;
        this.usage = usage == null ? AIUsage.empty() : usage;
        this.finishReason = finishReason;
        this.model = model;
    }

    /** Texte de la réponse (peut être null/vide si le modèle demande des outils). */
    public String getContent() { return content; }
    public List<AIToolCall> getToolCalls() { return toolCalls; }
    public AIUsage getUsage() { return usage; }
    public String getFinishReason() { return finishReason; }
    public String getModel() { return model; }

    /** true => il faut exécuter les outils puis rappeler le modèle. */
    public boolean hasToolCalls() { return !toolCalls.isEmpty(); }

    /** Convertit la réponse en message à ajouter à l'historique. */
    public AIMessage toMessage() {
        return AIMessage.assistant(content, toolCalls);
    }
}
