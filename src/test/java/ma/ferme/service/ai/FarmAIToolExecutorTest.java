package ma.ferme.service.ai;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import ma.ferme.dto.ai.FarmAIFinancialDTO;
import ma.ferme.dto.ai.FarmAIStockDTO;
import ma.ferme.model.ai.AIToolCall;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FarmAIToolExecutorTest {

    private FarmAIToolExecutor executor;

    @BeforeEach
    void setUp() {
        FarmAIReadOnlyService stubService = new FarmAIReadOnlyService(null) {
            @Override
            public List<FarmAIStockDTO> getStockParFerme(Integer idFerme) {
                return List.of(new FarmAIStockDTO(
                    1, "Ferme Souss",
                    new BigDecimal("500.0"), new BigDecimal("200.0"), new BigDecimal("300.0")
                ));
            }

            @Override
            public List<FarmAIFinancialDTO> getBilanFinancier(Integer idFerme, Integer annee) {
                return List.of(new FarmAIFinancialDTO(
                    1, "Ferme Souss",
                    new BigDecimal("90000"), new BigDecimal("30000"), new BigDecimal("20000"), new BigDecimal("40000")
                ));
            }

            @Override
            public long getNombreClientsInscrits() {
                return 12;
            }

            @Override
            public long getNombreClientsAcheteursUniques(Integer idFerme) {
                return idFerme == null ? 7 : 3;
            }
        };
        executor = new FarmAIToolExecutor(stubService);
    }

    @Test
    void testExecuteGetFarmsStockReturnsJson() {
        AIToolCall call = new AIToolCall("call_1", "get_farms_stock", Map.of("id_ferme", 1));
        String json = executor.execute(call);
        assertTrue(json.contains("Ferme Souss"));
        assertTrue(json.contains("300.0"));
    }

    @Test
    void testExecuteGetFarmsFinancialSummaryReturnsJson() {
        AIToolCall call = new AIToolCall("call_2", "get_farms_financial_summary", Map.of("annee", 2026));
        String json = executor.execute(call);
        assertTrue(json.contains("40000"));
    }

    @Test
    void testUnknownToolReturnsErrorJson() {
        AIToolCall call = new AIToolCall("call_3", "delete_all_farms", Map.of());
        String json = executor.execute(call);
        assertTrue(json.contains("error"));
        assertTrue(json.contains("inconnu"));
    }

    @Test
    void testNullToolCallReturnsErrorJson() {
        String json = executor.execute(null);
        assertTrue(json.contains("error"));
    }

    @Test
    void testExecuteClientStatisticsTools() {
        String registered = executor.execute(
            new AIToolCall("call_4", "get_registered_clients_count", Map.of())
        );
        String globalBuyers = executor.execute(
            new AIToolCall("call_5", "get_unique_purchasing_clients_count", Map.of())
        );
        String farmBuyers = executor.execute(
            new AIToolCall("call_6", "get_unique_purchasing_clients_count", Map.of("id_ferme", 2))
        );

        assertEquals("12", registered);
        assertEquals("7", globalBuyers);
        assertEquals("3", farmBuyers);
    }

    @Test
    void testClientStatisticsToolsAreRegisteredWithFarmSemantics() {
        String schemas = new FarmAIToolRegistry().getToolSchemas().toString();
        assertTrue(schemas.contains("get_registered_clients_count"));
        assertTrue(schemas.contains("get_unique_purchasing_clients_count"));
        assertTrue(schemas.contains("id_ferme"));
        assertTrue(schemas.contains("annulées"));
        assertTrue(schemas.contains("toutes les fermes"));
    }

    @Test
    void testClientStatisticsToolReturnsServiceErrorsAsJson() {
        FarmAIReadOnlyService failingService = new FarmAIReadOnlyService(null) {
            @Override
            public long getNombreClientsInscrits() {
                throw new IllegalStateException("database unavailable");
            }
        };
        FarmAIToolExecutor failingExecutor = new FarmAIToolExecutor(failingService);

        String json = failingExecutor.execute(
            new AIToolCall("call_7", "get_registered_clients_count", Map.of())
        );

        assertTrue(json.contains("error"));
        assertTrue(json.contains("database unavailable"));
    }
}