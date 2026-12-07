package ma.ferme.service.ai;

import java.util.List;
import java.util.Map;

public class FarmAIToolRegistry {

    public List<Map<String, Object>> getToolSchemas() {
        return List.of(
            buildTool(
                "get_farms_stock",
                "Récupère le total récolté (kg), le total vendu (kg) et le stock disponible (kg) par ferme.",
                Map.of("id_ferme", Map.of("type", "integer", "description", "ID optionnel d'une ferme précise"))
            ),
            buildTool(
                "get_farms_sales",
                "Récupère le nombre de ventes, le chiffre d'affaires (MAD) et les créances en attente par ferme.",
                Map.of(
                    "id_ferme", Map.of("type", "integer", "description", "ID optionnel d'une ferme"),
                    "date_debut", Map.of("type", "string", "description", "Date début ISO (YYYY-MM-DD), optionnelle"),
                    "date_fin", Map.of("type", "string", "description", "Date fin ISO (YYYY-MM-DD), optionnelle")
                )
            ),
            buildTool(
                "get_farms_production",
                "Récupère la production récoltée (kg) ventilée par ferme, variété et nombre de serres.",
                Map.of(
                    "id_ferme", Map.of("type", "integer", "description", "ID optionnel d'une ferme"),
                    "date_debut", Map.of("type", "string", "description", "Date début ISO (YYYY-MM-DD), optionnelle"),
                    "date_fin", Map.of("type", "string", "description", "Date fin ISO (YYYY-MM-DD), optionnelle")
                )
            ),
            buildTool(
                "get_farms_financial_summary",
                "Récupère le bilan financier annuel (revenus ventes, dépenses, masse salariale, bénéfice net en MAD) par ferme.",
                Map.of(
                    "id_ferme", Map.of("type", "integer", "description", "ID optionnel d'une ferme"),
                    "annee", Map.of("type", "integer", "description", "Année fiscale (ex: 2026), optionnelle")
                )
            )
        );
    }

    private Map<String, Object> buildTool(String name, String description, Map<String, Object> properties) {
        return Map.of(
            "type", "function",
            "function", Map.of(
                "name", name,
                "description", description,
                "parameters", Map.of(
                    "type", "object",
                    "properties", properties
                )
            )
        );
    }
}