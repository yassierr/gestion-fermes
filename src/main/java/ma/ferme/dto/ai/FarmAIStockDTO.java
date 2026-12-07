// FarmAIStockDTO.java
package ma.ferme.dto.ai;

import java.math.BigDecimal;

public record FarmAIStockDTO(
    int idFerme,
    String nomFerme,
    BigDecimal totalRecolteKg,
    BigDecimal totalVenduKg,
    BigDecimal stockDisponibleKg
) {}
