package ma.ferme.model.ai;

/**
 * Consommation de tokens d'un appel au modèle IA.
 * [Contrat J1] - ne pas modifier sans prévenir Yassir.
 *
 * @author Yassir
 * @version 1.0
 */
public class AIUsage {

    private final int promptTokens;
    private final int completionTokens;
    private final int totalTokens;

    public AIUsage(int promptTokens, int completionTokens, int totalTokens) {
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
        this.totalTokens = totalTokens;
    }

    public static AIUsage empty() {
        return new AIUsage(0, 0, 0);
    }

    public int getPromptTokens() { return promptTokens; }
    public int getCompletionTokens() { return completionTokens; }
    public int getTotalTokens() { return totalTokens; }

    @Override
    public String toString() {
        return "AIUsage{prompt=" + promptTokens + ", completion=" + completionTokens
                + ", total=" + totalTokens + "}";
    }
}