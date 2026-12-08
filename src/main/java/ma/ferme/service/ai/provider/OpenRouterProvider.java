package ma.ferme.service.ai.provider;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import ma.ferme.config.AIConfig;
import ma.ferme.model.ai.AIMessage;
import ma.ferme.model.ai.AIRequest;
import ma.ferme.model.ai.AIResponse;
import ma.ferme.model.ai.AIToolCall;
import ma.ferme.model.ai.AIUsage;

/**
 * Fournisseur IA basé sur l'API OpenRouter (format compatible OpenAI :
 * {@code POST /chat/completions}).
 * <p>
 * L'appel est bloquant : à lancer depuis un {@code Task} JavaFX, jamais sur le thread
 * de l'interface. Les erreurs (clé absente ou invalide, crédits, quota, réseau, délai
 * dépassé, réponse illisible) sont converties en {@link AIProviderException} avec un
 * message en français destiné à l'utilisateur. La clé API n'apparaît jamais dans ces
 * messages.
 *
 * @author Yassir Hikou
 * @version 1.0
 */
public class OpenRouterProvider implements AIProvider {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> TYPE_MAP = new TypeReference<>() { };
    private static final int MAX_DETAIL_ERREUR = 200;

    private final String baseUrl;
    private final String apiKey;
    private final String modeleParDefaut;
    private final int timeoutSeconds;
    private final HttpClient client;

    /** Crée le fournisseur avec la configuration de {@link AIConfig}. */
    public OpenRouterProvider() {
        this(AIConfig.getBaseUrl(), AIConfig.getApiKey(), AIConfig.getModel(),
                AIConfig.getTimeoutSeconds(),
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    /**
     * Crée le fournisseur avec des paramètres donnés (utile pour les tests).
     *
     * @param baseUrl         URL de base de l'API (ex. {@code https://openrouter.ai/api/v1})
     * @param apiKey          clé API OpenRouter
     * @param modeleParDefaut modèle utilisé quand la requête n'en précise pas
     * @param timeoutSeconds  délai maximal d'un appel, en secondes
     * @param client          client HTTP à utiliser
     */
    public OpenRouterProvider(String baseUrl, String apiKey, String modeleParDefaut,
                              int timeoutSeconds, HttpClient client) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.strip().replaceAll("/+$", "");
        this.apiKey = apiKey;
        this.modeleParDefaut = modeleParDefaut;
        this.timeoutSeconds = timeoutSeconds;
        this.client = client;
    }

    @Override
    public String getName() {
        return "OpenRouter";
    }

    @Override
    public AIResponse chat(AIRequest request) throws AIProviderException {
        if (apiKey == null || apiKey.isBlank()) {
            throw new AIProviderException("La clé API OpenRouter est absente. Définissez la variable "
                    + "d'environnement OPENROUTER_API_KEY ou ai.openrouter.api-key dans config.properties.");
        }
        String corps = construireCorps(request, modeleParDefaut);

        HttpRequest http;
        try {
            http = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Authorization", "Bearer " + apiKey.strip())
                    .header("Content-Type", "application/json")
                    .header("X-Title", "Gestion Fermes - FarmAI")
                    .POST(HttpRequest.BodyPublishers.ofString(corps, StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException e) {
            throw new AIProviderException("L'adresse OpenRouter configurée est invalide : " + baseUrl, e);
        }

        HttpResponse<String> reponse;
        try {
            reponse = client.send(http, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException e) {
            throw new AIProviderException("OpenRouter n'a pas répondu dans le délai de "
                    + timeoutSeconds + " secondes. Réessayez.", e);
        } catch (IOException e) {
            throw new AIProviderException("Impossible de joindre OpenRouter. Vérifiez la connexion Internet.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AIProviderException("L'appel à OpenRouter a été interrompu.", e);
        }

        if (reponse.statusCode() != 200) {
            throw erreurHttp(reponse.statusCode(), reponse.body());
        }
        return lireReponse(reponse.body());
    }

    // ------------------------------------------------------------------
    // Requête
    // ------------------------------------------------------------------

    /**
     * Construit le corps JSON de la requête au format OpenAI / OpenRouter.
     *
     * @param request         la requête applicative
     * @param modeleParDefaut modèle utilisé si la requête n'en précise pas
     * @return le JSON à envoyer
     * @throws AIProviderException si la requête ne peut pas être convertie en JSON
     */
    static String construireCorps(AIRequest request, String modeleParDefaut) throws AIProviderException {
        try {
            ObjectNode racine = MAPPER.createObjectNode();
            String modele = (request.getModel() == null || request.getModel().isBlank())
                    ? modeleParDefaut : request.getModel();
            racine.put("model", modele);
            racine.put("temperature", request.getTemperature());
            racine.put("max_tokens", request.getMaxTokens());

            ArrayNode messages = racine.putArray("messages");
            for (AIMessage m : request.getMessages()) {
                messages.add(messageVersJson(m));
            }
            if (!request.getTools().isEmpty()) {
                racine.set("tools", MAPPER.valueToTree(request.getTools()));
                racine.put("tool_choice", "auto");
            }
            return MAPPER.writeValueAsString(racine);
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new AIProviderException("Impossible de préparer la requête pour OpenRouter.", e);
        }
    }

    private static ObjectNode messageVersJson(AIMessage m) throws JsonProcessingException {
        ObjectNode n = MAPPER.createObjectNode();
        n.put("role", m.getRole().name().toLowerCase(Locale.ROOT));
        n.put("content", m.getContent() == null ? "" : m.getContent());
        switch (m.getRole()) {
            case TOOL -> n.put("tool_call_id", m.getToolCallId());
            case ASSISTANT -> {
                if (m.hasToolCalls()) {
                    ArrayNode appels = n.putArray("tool_calls");
                    for (AIToolCall c : m.getToolCalls()) {
                        ObjectNode appel = appels.addObject();
                        appel.put("id", c.getId());
                        appel.put("type", "function");
                        ObjectNode fonction = appel.putObject("function");
                        fonction.put("name", c.getName());
                        // Dans l'API, les arguments sont une chaîne JSON, pas un objet.
                        fonction.put("arguments", MAPPER.writeValueAsString(c.getArguments()));
                    }
                }
            }
            default -> { }
        }
        return n;
    }

    // ------------------------------------------------------------------
    // Réponse
    // ------------------------------------------------------------------

    /**
     * Convertit le JSON retourné par OpenRouter en {@link AIResponse}.
     *
     * @param corps le corps de la réponse HTTP (statut 200)
     * @return la réponse applicative (texte et/ou appels d'outils, consommation)
     * @throws AIProviderException si le JSON est illisible ou contient une erreur
     */
    static AIResponse lireReponse(String corps) throws AIProviderException {
        JsonNode racine;
        try {
            racine = MAPPER.readTree(corps);
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new AIProviderException("La réponse d'OpenRouter est illisible.", e);
        }
        if (racine == null || racine.isMissingNode()) {
            throw new AIProviderException("La réponse d'OpenRouter est vide.");
        }
        // OpenRouter peut renvoyer une erreur avec un statut HTTP 200.
        if (racine.hasNonNull("error")) {
            throw new AIProviderException("Erreur OpenRouter : " + extraireMessageErreur(corps),
                    racine.path("error").path("code").asInt(0), null);
        }

        JsonNode choix = racine.path("choices").path(0);
        if (choix.isMissingNode() || choix.isNull()) {
            throw new AIProviderException("Le modèle n'a retourné aucune réponse. Réessayez.");
        }
        JsonNode message = choix.path("message");
        String contenu = message.path("content").asText(null);

        List<AIToolCall> appels = new ArrayList<>();
        JsonNode noeudAppels = message.path("tool_calls");
        for (int i = 0; i < noeudAppels.size(); i++) {
            JsonNode tc = noeudAppels.get(i);
            String nom = tc.path("function").path("name").asText("");
            if (nom.isBlank()) {
                continue;
            }
            String id = tc.path("id").asText("");
            if (id.isBlank()) {
                id = "call_" + i;
            }
            appels.add(new AIToolCall(id, nom, lireArguments(tc.path("function").path("arguments"))));
        }

        JsonNode u = racine.path("usage");
        int prompt = u.path("prompt_tokens").asInt(0);
        int completion = u.path("completion_tokens").asInt(0);
        int total = u.has("total_tokens") ? u.path("total_tokens").asInt(0) : prompt + completion;

        return new AIResponse(contenu, appels, new AIUsage(prompt, completion, total),
                choix.path("finish_reason").asText(null), racine.path("model").asText(null));
    }

    /** Les arguments arrivent en général sous forme de chaîne JSON, parfois d'objet. */
    private static Map<String, Object> lireArguments(JsonNode noeud) {
        try {
            Map<String, Object> resultat = null;
            if (noeud.isTextual() && !noeud.asText().isBlank()) {
                resultat = MAPPER.readValue(noeud.asText(), TYPE_MAP);
            } else if (noeud.isObject()) {
                resultat = MAPPER.convertValue(noeud, TYPE_MAP);
            }
            if (resultat != null) {
                return resultat;
            }
        } catch (JsonProcessingException | IllegalArgumentException e) {
            // Arguments mal formés : l'outil les recevra vides et validera ses paramètres.
        }
        return new HashMap<>();
    }

    // ------------------------------------------------------------------
    // Erreurs
    // ------------------------------------------------------------------

    private static AIProviderException erreurHttp(int statut, String corps) {
        String detail = extraireMessageErreur(corps);
        String message = switch (statut) {
            case 401 -> "La clé API OpenRouter est invalide ou a été révoquée (HTTP 401).";
            case 402 -> "Crédits OpenRouter insuffisants (HTTP 402).";
            case 404 -> "Modèle ou fonctionnalité introuvable chez OpenRouter (HTTP 404). "
                    + "Vérifiez ai.openrouter.model et que ce modèle accepte les outils.";
            case 429 -> "Limite de requêtes OpenRouter atteinte (modèle gratuit). Réessayez dans un instant.";
            default -> "Erreur OpenRouter (HTTP " + statut + ").";
        };
        if (!detail.isBlank()) {
            message += " Détail : " + detail;
        }
        return new AIProviderException(message, statut, null);
    }

    private static String extraireMessageErreur(String corps) {
        if (corps == null || corps.isBlank()) {
            return "";
        }
        try {
            JsonNode erreur = MAPPER.readTree(corps).path("error");
            String message = erreur.isTextual() ? erreur.asText() : erreur.path("message").asText("");
            if (!message.isBlank()) {
                return tronquer(message);
            }
        } catch (JsonProcessingException | IllegalArgumentException e) {
            // corps non JSON : on retombe sur le texte brut
        }
        return tronquer(corps.strip());
    }

    private static String tronquer(String texte) {
        return texte.length() <= MAX_DETAIL_ERREUR ? texte : texte.substring(0, MAX_DETAIL_ERREUR) + "...";
    }
}