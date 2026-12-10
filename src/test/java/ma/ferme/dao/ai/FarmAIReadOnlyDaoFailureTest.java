package ma.ferme.dao.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.SQLException;
import ma.ferme.dao.DaoException;
import org.junit.jupiter.api.Test;

class FarmAIReadOnlyDaoFailureTest {

    @Test
    void wrapsConnectionFailuresForClientStatistics() {
        FarmAIReadOnlyDao dao = new FarmAIReadOnlyDao(() -> {
            throw new SQLException("connection unavailable");
        });

        DaoException registeredError = assertThrows(DaoException.class, dao::countRegisteredClients);
        DaoException buyersError = assertThrows(
            DaoException.class,
            () -> dao.countUniquePurchasingClients(null)
        );

        assertEquals("Erreur lecture nombre de clients IA : connection unavailable", registeredError.getMessage());
        assertEquals(
            "Erreur lecture nombre de clients acheteurs IA : connection unavailable",
            buyersError.getMessage()
        );
    }
}
