package ma.ferme.model.ai;

import java.util.Collections;
import java.util.Map;

/**
 * Demande d'appel d'outil émise par le modèle IA.
 * Exemple : name = "get_stock_summary", arguments = {"fermeId": 3}.
 * [Contrat J1] - ne pas modifier sans prévenir Yassir.
 *
 * @author Yassir
 * @version 1.0
 */
public class AIToolCall {

    private final String id;
    private final String name;
    private final Map<String, Object> arguments;

    public AIToolCall(String id, String name, Map<String, Object> arguments) {
        this.id = id;
        this.name = name;
        this.arguments = arguments == null ? Collections.emptyMap() : arguments;
    }

    /** Identifiant fourni par le modèle (à renvoyer dans le message de rôle TOOL). */
    public String getId() { return id; }

    /** Nom de l'outil demandé (doit exister dans FarmAIToolRegistry). */
    public String getName() { return name; }

    /** Arguments déjà parsés (jamais null). */
    public Map<String, Object> getArguments() { return arguments; }

    /** Argument texte, ou null s'il est absent. */
    public String getString(String key) {
        Object v = arguments.get(key);
        return v == null ? null : v.toString();
    }

    /** Argument entier, ou null s'il est absent ou invalide. */
    public Integer getInteger(String key) {
        Object v = arguments.get(key);
        if (v == null) return null;
        if (v instanceof Number) return ((Number) v).intValue();
        try {
            return Integer.valueOf(v.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public String toString() {
        return "AIToolCall{id=" + id + ", name=" + name + ", arguments=" + arguments + "}";
    }
}