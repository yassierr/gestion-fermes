package ma.ferme.service.ai;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.time.LocalDate;
import java.util.Map;
import ma.ferme.model.ai.AIToolCall;

public class FarmAIToolExecutor {

    private final FarmAIReadOnlyService readOnlyService;
    private final Gson gson;

    public FarmAIToolExecutor() {
        this(new FarmAIReadOnlyService());
    }

    public FarmAIToolExecutor(FarmAIReadOnlyService readOnlyService) {
        this.readOnlyService = readOnlyService;
        this.gson = new GsonBuilder().serializeNulls().create();
    }

    public String execute(AIToolCall toolCall) {
        if (toolCall == null || toolCall.getName() == null) {
            return gson.toJson(Map.of("error", "Appel d'outil invalide."));
        }

        Map<String, Object> args = toolCall.getArguments() != null ? toolCall.getArguments() : Map.of();
        Integer idFerme = parseInteger(args.get("id_ferme"));

        try {
            Object data = switch (toolCall.getName()) {
                case "get_farms_stock" -> readOnlyService.getStockParFerme(idFerme);
                case "get_farms_sales" -> readOnlyService.getVentesParFerme(
                    idFerme, parseDate(args.get("date_debut")), parseDate(args.get("date_fin"))
                );
                case "get_farms_production" -> readOnlyService.getProductionParFerme(
                    idFerme, parseDate(args.get("date_debut")), parseDate(args.get("date_fin"))
                );
                case "get_farms_financial_summary" -> readOnlyService.getBilanFinancier(
                    idFerme, parseInteger(args.get("annee"))
                );
                case "get_registered_clients_count" -> readOnlyService.getNombreClientsInscrits();
                case "get_unique_purchasing_clients_count" ->
                    readOnlyService.getNombreClientsAcheteursUniques(idFerme);
                default -> Map.of("error", "Outil non autorisé ou inconnu : " + toolCall.getName());
            };
            return gson.toJson(data);
        } catch (Exception e) {
            return gson.toJson(Map.of("error", e.getMessage()));
        }
    }

    private Integer parseInteger(Object val) {
        if (val == null) return null;
        if (val instanceof Number num) return num.intValue();
        try {
            return Integer.parseInt(val.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private LocalDate parseDate(Object val) {
        if (val == null || val.toString().isBlank()) return null;
        try {
            return LocalDate.parse(val.toString().trim());
        } catch (Exception e) {
            return null;
        }
    }
}