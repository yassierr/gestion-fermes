// FarmAISalesDTO.java
package ma.ferme.dto.ai;

import java.math.BigDecimal;

public record FarmAISalesDTO(
    int idFerme,
    String nomFerme,
    long nombreVentes,
    BigDecimal chiffreAffairesMad,
    BigDecimal creancesEnAttenteMad
) {}