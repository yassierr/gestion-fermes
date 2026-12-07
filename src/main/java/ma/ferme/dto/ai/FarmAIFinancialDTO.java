// FarmAIFinancialDTO.java
package ma.ferme.dto.ai;

import java.math.BigDecimal;

public record FarmAIFinancialDTO(
    int idFerme,
    String nomFerme,
    BigDecimal revenusVentesMad,
    BigDecimal depensesOperationnellesMad,
    BigDecimal masseSalarialePayeeMad,
    BigDecimal beneficeNetMad
) {}