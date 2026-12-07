package ma.ferme.model.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Requête envoyée au fournisseur IA.
 * Les outils sont au format OpenAI/OpenRouter :
 * {"type":"function","function":{"name":...,"description":...,"parameters":{JSON Schema}}}
 * représentés ici par des Map (FarmAIToolRegistry les fabrique).
 * [Contrat J1] - ne pas modifier sans prévenir Yassir.
 *
 * @author Yassir
 * @version 1.0
 */
public class AIRequest {

    private final String model; // null => modèle par défaut de AIConfig
    private final List<AIMessage> messages;
    private final List<Map<String, Object>> tools;
    private final double temperature;
    private final int maxTokens;

    private AIRequest(Builder b) {
        this.model = b.model;
        this.messages = Collections.unmodifiableList(new ArrayList<>(b.messages));
        this.tools = Collections.unmodifiableList(new ArrayList<>(b.tools));
        this.temperature = b.temperature;
        this.maxTokens = b.maxTokens;
    }

    public String getModel() { return model; }
    public List<AIMessage> getMessages() { return messages; }
    public List<Map<String, Object>> getTools() { return tools; }
    public double getTemperature() { return temperature; }
    public int getMaxTokens() { return maxTokens; }

    public static Builder builder() { return new Builder(); }

    public static class Builder {
        private String model;
        private List<AIMessage> messages = new ArrayList<>();
        private List<Map<String, Object>> tools = new ArrayList<>();
        private double temperature = 0.2; // faible : réponses factuelles sur les données
        private int maxTokens = 1024;

        public Builder model(String model) { this.model = model; return this; }
        public Builder messages(List<AIMessage> messages) { this.messages = new ArrayList<>(messages); return this; }
        public Builder addMessage(AIMessage m) { this.messages.add(m); return this; }
        public Builder tools(List<Map<String, Object>> tools) { this.tools = new ArrayList<>(tools); return this; }
        public Builder temperature(double t) { this.temperature = t; return this; }
        public Builder maxTokens(int n) { this.maxTokens = n; return this; }
        public AIRequest build() { return new AIRequest(this); }
    }
}