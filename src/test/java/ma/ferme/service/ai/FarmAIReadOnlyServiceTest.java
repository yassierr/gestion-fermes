package ma.ferme.service.ai;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import ma.ferme.dao.DaoException;
import ma.ferme.dao.ai.FarmAIReadOnlyDao;
import ma.ferme.dto.ai.FarmAIStockDTO;
import ma.ferme.model.enums.RoleUtilisateur;
import ma.ferme.security.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FarmAIReadOnlyServiceTest {

    private FarmAIReadOnlyService service;

    @BeforeEach
    void setUp() {
        FarmAIReadOnlyDao stubDao = new FarmAIReadOnlyDao(() -> null) {
            @Override
            public List<FarmAIStockDTO> findStockByFerme(Integer idFerme) {
                return List.of(new FarmAIStockDTO(
                    1, "Ferme Atlas",
                    new BigDecimal("1000.00"), new BigDecimal("400.00"), new BigDecimal("600.00")
                ));
            }
        };
        service = new FarmAIReadOnlyService(stubDao);
    }

    @AfterEach
    void tearDown() {
        Session.fermer();
    }

    private void connecterAvecRole(RoleUtilisateur role) {
        Integer idFerme = role == RoleUtilisateur.ADMIN ? null : 1;
        Session.ouvrir(1, "Test User", role.name(), idFerme);
    }

    @Test
    void testNonAdminThrowsSecurityException() {
        connecterAvecRole(RoleUtilisateur.RESPONSABLE);
        assertThrows(SecurityException.class, () -> service.getStockParFerme(null));
    }

    @Test
    void testUnauthenticatedThrowsSecurityException() {
        Session.fermer();
        assertThrows(SecurityException.class, () -> service.getBilanFinancier(null, 2026));
    }

    @Test
    void testInvalidDatePeriodThrowsIllegalArgumentException() {
        connecterAvecRole(RoleUtilisateur.ADMIN);
        LocalDate debut = LocalDate.of(2026, 6, 1);
        LocalDate fin = LocalDate.of(2026, 5, 1);
        assertThrows(IllegalArgumentException.class, () -> service.getVentesParFerme(null, debut, fin));
    }

    @Test
    void testAdminCanReadStock() throws Exception {
        connecterAvecRole(RoleUtilisateur.ADMIN);
        List<FarmAIStockDTO> result = service.getStockParFerme(1);
        assertEquals(1, result.size());
        assertEquals("Ferme Atlas", result.get(0).nomFerme());
    }

    @Test
    void testClientStatisticsRequireAdminBeforeDaoAccess() {
        connecterAvecRole(RoleUtilisateur.RESPONSABLE);
        assertThrows(SecurityException.class, service::getNombreClientsInscrits);
        assertThrows(SecurityException.class, () -> service.getNombreClientsAcheteursUniques(null));
    }

    @Test
    void testClientStatisticsPropagateDaoExceptions() {
        FarmAIReadOnlyDao failingDao = new FarmAIReadOnlyDao(() -> null) {
            @Override
            public long countRegisteredClients() {
                throw new DaoException("database unavailable", new IllegalStateException());
            }
        };
        FarmAIReadOnlyService failingService = new FarmAIReadOnlyService(failingDao);
        connecterAvecRole(RoleUtilisateur.ADMIN);

        DaoException error = assertThrows(DaoException.class, failingService::getNombreClientsInscrits);
        assertEquals("database unavailable", error.getMessage());
    }
}