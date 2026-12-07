package ma.ferme.dao.ai;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import ma.ferme.config.DatabaseConnection;
import ma.ferme.dto.ai.FarmAIFinancialDTO;
import ma.ferme.dto.ai.FarmAIProductionDTO;
import ma.ferme.dto.ai.FarmAISalesDTO;
import ma.ferme.dto.ai.FarmAIStockDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FarmAIReadOnlyDaoTest {

    private FarmAIReadOnlyDao dao;

    @BeforeEach
    void setUp() {
        dao = new FarmAIReadOnlyDao(DatabaseConnection::getConnection);
    }

    @Test
    void testFindStockByFermeReturnsNonNullList() throws Exception {
        List<FarmAIStockDTO> stocks = dao.findStockByFerme(null);
        assertNotNull(stocks);
        for (FarmAIStockDTO dto : stocks) {
            assertNotNull(dto.nomFerme());
            assertNotNull(dto.stockDisponibleKg());
        }
    }

    @Test
    void testFindSalesByFermeWithDateRange() throws Exception {
        List<FarmAISalesDTO> sales = dao.findSalesByFerme(
            null, LocalDate.of(2025, 1, 1), LocalDate.of(2026, 12, 31)
        );
        assertNotNull(sales);
    }

    @Test
    void testFindProductionByFerme() throws Exception {
        List<FarmAIProductionDTO> production = dao.findProductionByFerme(null, null, null);
        assertNotNull(production);
    }

    @Test
    void testFindFinancialSummary() throws Exception {
        List<FarmAIFinancialDTO> bilan = dao.findFinancialSummary(null, 2026);
        assertNotNull(bilan);
    }

    @Test
    void testReadOnlyConnectionRejectsWriteOperations() throws Exception {
        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setReadOnly(true);
            try (Statement stmt = conn.createStatement()) {
                assertThrows(SQLException.class, () ->
                    stmt.executeUpdate("UPDATE ferme SET nom = nom WHERE 1 = 0")
                );
            }
        }
    }
}