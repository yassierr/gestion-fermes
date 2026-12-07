// FarmAIProductionDTO.java
package ma.ferme.dto.ai;

import java.math.BigDecimal;

public record FarmAIProductionDTO(
    int idFerme,
    String nomFerme,
    String variete,
    int nombreSerres,
    BigDecimal poidsTotalKg
) {}