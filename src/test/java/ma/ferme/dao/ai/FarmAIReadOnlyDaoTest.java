package ma.ferme.dao.ai;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import ma.ferme.TestSupport;
import ma.ferme.config.DatabaseConnection;
import ma.ferme.dto.ai.FarmAIFinancialDTO;
import ma.ferme.dto.ai.FarmAIProductionDTO;
import ma.ferme.dto.ai.FarmAISalesDTO;
import ma.ferme.dto.ai.FarmAIStockDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FarmAIReadOnlyDaoTest {

    private FarmAIReadOnlyDao dao;
    private int adminId;
    private int clientId;
    private int clientAnnuleId;
    private int clientSansAchatId;
    private int fermeA;
    private int fermeB;
    private int fermeSansVente;
    private long clientsAvantTest;
    private long acheteursAvantTest;

    @BeforeEach
    void setUp() throws Exception {
        assumeTrue(TestSupport.baseDisponible(), "Base PostgreSQL non disponible : test ignore");
        dao = new FarmAIReadOnlyDao(DatabaseConnection::getConnection);
        clientsAvantTest = compterClientsEnregistre();
        acheteursAvantTest = compterAcheteursExistants();
        creerDonneesDeTest();
    }

    @AfterEach
    void nettoyer() throws Exception {
        if (fermeA == 0 && fermeB == 0 && fermeSansVente == 0 && adminId == 0) {
            return;
        }

        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                executer(conn, "DELETE FROM vente WHERE id_admin = ?", adminId);
                executer(conn, """
                    DELETE FROM ligne_paie
                    WHERE id_recu IN (SELECT id FROM recu_paie WHERE id_ferme IN (?, ?))
                       OR id_ouvrier IN (SELECT id FROM ouvrier WHERE id_ferme IN (?, ?))
                    """, fermeA, fermeB, fermeA, fermeB);
                executer(conn, "DELETE FROM recu_paie WHERE id_ferme IN (?, ?)", fermeA, fermeB);
                executer(conn, "DELETE FROM ouvrier WHERE id_ferme IN (?, ?)", fermeA, fermeB);
                executer(conn, "DELETE FROM depense WHERE id_ferme IN (?, ?)", fermeA, fermeB);
                executer(conn, "DELETE FROM recolte WHERE id_ferme IN (?, ?)", fermeA, fermeB);
                executer(conn, "DELETE FROM serre WHERE id_ferme IN (?, ?)", fermeA, fermeB);
                executer(conn, "DELETE FROM client WHERE id IN (?, ?, ?)",
                    clientId, clientAnnuleId, clientSansAchatId);
                executer(conn, "DELETE FROM utilisateur WHERE id = ?", adminId);
                executer(conn, "DELETE FROM ferme WHERE id IN (?, ?, ?)", fermeA, fermeB, fermeSansVente);
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    @Test
    void stockAgregeLesRecoltesEtExclutLesVentesAnnulees() throws Exception {
        FarmAIStockDTO stockA = dao.findStockByFerme(fermeA).get(0);
        FarmAIStockDTO stockB = dao.findStockByFerme(fermeB).get(0);

        assertDecimal("130.00", stockA.totalRecolteKg());
        assertDecimal("16.00", stockA.totalVenduKg());
        assertDecimal("114.00", stockA.stockDisponibleKg());
        assertDecimal("30.00", stockB.totalRecolteKg());
        assertDecimal("5.00", stockB.totalVenduKg());
        assertDecimal("25.00", stockB.stockDisponibleKg());
    }

    @Test
    void ventesComptentLesBonsUneFoisEtCalculentRevenusCreancesEtDates() throws Exception {
        List<FarmAISalesDTO> ventes = dao.findSalesByFerme(
            null, LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31)
        );
        FarmAISalesDTO venteA = ventes.stream()
            .filter(v -> v.idFerme() == fermeA)
            .findFirst()
            .orElseThrow();
        FarmAISalesDTO venteB = ventes.stream()
            .filter(v -> v.idFerme() == fermeB)
            .findFirst()
            .orElseThrow();

        assertEquals(2, venteA.nombreVentes());
        assertDecimal("90.00", venteA.chiffreAffairesMad());
        assertDecimal("80.00", venteA.creancesEnAttenteMad());
        assertEquals(2, venteB.nombreVentes());
        assertDecimal("25.00", venteB.chiffreAffairesMad());
        assertDecimal("20.00", venteB.creancesEnAttenteMad());

        List<FarmAISalesDTO> filtreFerme = dao.findSalesByFerme(
            fermeA, LocalDate.of(2026, 3, 10), LocalDate.of(2026, 3, 10)
        );
        assertEquals(1, filtreFerme.size());
        assertEquals(1, filtreFerme.get(0).nombreVentes());
        assertDecimal("80.00", filtreFerme.get(0).chiffreAffairesMad());
        assertDecimal("80.00", filtreFerme.get(0).creancesEnAttenteMad());
    }

    @Test
    void productionNeMultipliePasLesRecoltesEtFiltreLesDates() throws Exception {
        List<FarmAIProductionDTO> production = dao.findProductionByFerme(
            fermeA, LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 2)
        );

        assertEquals(1, production.size());
        assertEquals("Variété test", production.get(0).variete());
        assertEquals(2, production.get(0).nombreSerres());
        assertDecimal("30.00", production.get(0).poidsTotalKg());

        List<FarmAIProductionDTO> ancienneProduction = dao.findProductionByFerme(
            fermeA, LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 1)
        );
        assertEquals(1, ancienneProduction.size());
        assertDecimal("100.00", ancienneProduction.get(0).poidsTotalKg());
    }

    @Test
    void bilanFinancierUtiliseLesMontantsReelsEtLAnneeDemandee() throws Exception {
        List<FarmAIFinancialDTO> bilan = dao.findFinancialSummary(null, 2026);
        FarmAIFinancialDTO bilanA = bilan.stream()
            .filter(v -> v.idFerme() == fermeA)
            .findFirst()
            .orElseThrow();
        FarmAIFinancialDTO bilanB = bilan.stream()
            .filter(v -> v.idFerme() == fermeB)
            .findFirst()
            .orElseThrow();

        assertDecimal("90.00", bilanA.revenusVentesMad());
        assertDecimal("7.00", bilanA.depensesOperationnellesMad());
        assertDecimal("15.00", bilanA.masseSalarialePayeeMad());
        assertDecimal("68.00", bilanA.beneficeNetMad());
        assertDecimal("25.00", bilanB.revenusVentesMad());
        assertDecimal("3.00", bilanB.depensesOperationnellesMad());
        assertDecimal("4.00", bilanB.masseSalarialePayeeMad());
        assertDecimal("18.00", bilanB.beneficeNetMad());

        List<FarmAIFinancialDTO> filtreFerme = dao.findFinancialSummary(fermeA, 2026);
        assertEquals(1, filtreFerme.size());
        assertEquals(fermeA, filtreFerme.get(0).idFerme());
    }

    @Test
    void clientsInscritsIncluentLesInactifsEtRestentGlobaux() throws Exception {
        assertEquals(clientsAvantTest + 3, dao.countRegisteredClients());
    }

    @Test
    void clientsAcheteursSontUniquesEtExcluentLesVentesAnnulees() throws Exception {
        assertEquals(acheteursAvantTest + 1, dao.countUniquePurchasingClients(null));
        assertEquals(1, dao.countUniquePurchasingClients(fermeA));
        assertEquals(1, dao.countUniquePurchasingClients(fermeB));
        assertEquals(0, dao.countUniquePurchasingClients(fermeSansVente));
    }

    @Test
    void readOnlyConnectionRejectsWriteOperations() throws Exception {
        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            conn.setReadOnly(true);
            try (Statement stmt = conn.createStatement()) {
                assertThrows(SQLException.class, () ->
                    stmt.executeUpdate("UPDATE ferme SET nom = nom WHERE 1 = 0")
                );
            }
        }
    }

    private void creerDonneesDeTest() throws SQLException {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        adminId = inserer("INSERT INTO utilisateur (nom_complet, login, mot_de_passe_hash, role) "
            + "VALUES (?, ?, ?, 'ADMIN') RETURNING id", "FarmAI test", "farm-ai-" + suffix, "test");
        fermeA = inserer("INSERT INTO ferme (nom, localisation) VALUES (?, ?) RETURNING id",
            "FarmAI A " + suffix, "Agadir");
        fermeB = inserer("INSERT INTO ferme (nom, localisation) VALUES (?, ?) RETURNING id",
            "FarmAI B " + suffix, "Agadir");
        fermeSansVente = inserer("INSERT INTO ferme (nom, localisation) VALUES (?, ?) RETURNING id",
            "FarmAI no sales " + suffix, "Agadir");
        clientId = inserer("INSERT INTO client (code, nom, type, actif) "
            + "VALUES (?, ?, 'GROSSISTE', FALSE) RETURNING id", "F" + suffix, "FarmAI test");
        clientAnnuleId = inserer("INSERT INTO client (code, nom, type) "
            + "VALUES (?, ?, 'GROSSISTE') RETURNING id", "C" + suffix, "FarmAI cancelled");
        clientSansAchatId = inserer("INSERT INTO client (code, nom, type) "
            + "VALUES (?, ?, 'GROSSISTE') RETURNING id", "N" + suffix, "FarmAI no purchase");

        inserer("INSERT INTO serre (nom, surface_m2, id_ferme) VALUES (?, ?, ?)",
            "Serre A1 " + suffix, new BigDecimal("10"), fermeA);
        inserer("INSERT INTO serre (nom, surface_m2, id_ferme) VALUES (?, ?, ?)",
            "Serre A2 " + suffix, new BigDecimal("10"), fermeA);
        inserer("INSERT INTO serre (nom, surface_m2, id_ferme) VALUES (?, ?, ?)",
            "Serre B1 " + suffix, new BigDecimal("10"), fermeB);

        insererRecolte(fermeA, LocalDateTime.of(2026, 3, 1, 8, 0), "10.00");
        insererRecolte(fermeA, LocalDateTime.of(2026, 3, 2, 8, 0), "20.00");
        insererRecolte(fermeA, LocalDateTime.of(2025, 3, 1, 8, 0), "100.00");
        insererRecolte(fermeB, LocalDateTime.of(2026, 3, 2, 8, 0), "30.00");

        int livraison = insererVente("2026-03-10", "LIVREE", suffix);
        insererLigne(livraison, fermeA, "2", "10");
        insererLigne(livraison, fermeA, "3", "20");
        insererLigne(livraison, fermeB, "4", "5");

        int payee = insererVente("2026-03-11", "PAYEE", suffix);
        insererLigne(payee, fermeA, "1", "10");
        insererLigne(payee, fermeB, "1", "5");

        int annulee = insererVente("2026-03-12", "ANNULEE", suffix);
        insererLigne(annulee, fermeA, "100", "1");
        int annuleeSeule = insererVente("2026-03-13", "ANNULEE", suffix, clientAnnuleId);
        insererLigne(annuleeSeule, fermeA, "1", "1");

        int ancienne = insererVente("2025-03-10", "LIVREE", suffix);
        insererLigne(ancienne, fermeA, "10", "10");

        inserer("INSERT INTO depense (date_depense, categorie, montant, id_ferme) "
            + "VALUES ('2026-03-01', 'AUTRE', 7, ?)", fermeA);
        inserer("INSERT INTO depense (date_depense, categorie, montant, id_ferme) "
            + "VALUES ('2025-03-01', 'AUTRE', 999, ?)", fermeA);
        inserer("INSERT INTO depense (date_depense, categorie, montant, id_ferme) "
            + "VALUES ('2026-03-01', 'AUTRE', 3, ?)", fermeB);

        int ouvrierA1 = insererOuvrier(fermeA, "A", suffix);
        int ouvrierA2 = insererOuvrier(fermeA, "B", suffix);
        int ouvrierB = insererOuvrier(fermeB, "C", suffix);
        int recuA = insererRecu(fermeA, adminId, "15.00", "2026-03-15", suffix + "-A");
        insererLignePaie(recuA, ouvrierA1, "10.00");
        insererLignePaie(recuA, ouvrierA2, "5.00");
        int recuB = insererRecu(fermeB, adminId, "4.00", "2026-03-15", suffix + "-B");
        insererLignePaie(recuB, ouvrierB, "4.00");
        int ancienRecu = insererRecu(fermeA, adminId, "100.00", "2025-03-15", suffix + "-C");
        insererLignePaie(ancienRecu, ouvrierA1, "100.00");
    }

    private void insererRecolte(int idFerme, LocalDateTime date, String poids) throws SQLException {
        inserer("INSERT INTO recolte (date_heure, poids_kg, variete, id_ferme) VALUES (?, ?, ?, ?)",
            Timestamp.valueOf(date), new BigDecimal(poids), "Variété test", idFerme);
    }

    private int insererVente(String date, String statut, String suffix) throws SQLException {
        return insererVente(date, statut, suffix, clientId);
    }

    private int insererVente(String date, String statut, String suffix, int idClient) throws SQLException {
        return inserer("INSERT INTO vente (numero_bon, date_livraison, statut, date_paiement, id_client, id_admin) "
                + "VALUES (?, ?, ?::statut_vente, ?, ?, ?) RETURNING id",
            "FAI-" + suffix + "-" + date.substring(2, 4) + date.substring(5, 7) + date.substring(8, 10),
            Date.valueOf(LocalDate.parse(date)),
            statut,
            "PAYEE".equals(statut) ? Date.valueOf(LocalDate.parse(date).plusDays(1)) : null,
            idClient,
            adminId);
    }

    private long compterClientsEnregistre() throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection();
             Statement stmt = conn.createStatement();
             var rs = stmt.executeQuery("SELECT COUNT(*) FROM client")) {
            assertTrue(rs.next());
            return rs.getLong(1);
        }
    }

    private long compterAcheteursExistants() throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection();
             Statement stmt = conn.createStatement();
             var rs = stmt.executeQuery("""
                 SELECT COUNT(DISTINCT v.id_client)
                 FROM vente v
                 JOIN ligne_vente lv ON lv.id_vente = v.id
                 WHERE v.statut <> 'ANNULEE'
                 """)) {
            assertTrue(rs.next());
            return rs.getLong(1);
        }
    }

    private void insererLigne(int idVente, int idFerme, String quantite, String prix) throws SQLException {
        inserer("INSERT INTO ligne_vente (quantite_kg, prix_kg, id_vente, id_ferme) VALUES (?, ?, ?, ?)",
            new BigDecimal(quantite), new BigDecimal(prix), idVente, idFerme);
    }

    private int insererOuvrier(int idFerme, String suffixPart, String suffix) throws SQLException {
        return inserer("INSERT INTO ouvrier "
                + "(matricule, cin, nom_prenom, salaire_journalier, id_ferme) VALUES (?, ?, ?, 1, ?) RETURNING id",
            "FAI-" + suffix + suffixPart,
            "CIN-" + suffix + suffixPart,
            "FarmAI " + suffixPart,
            idFerme);
    }

    private int insererRecu(int idFerme, int agentId, String total, String date, String numero) throws SQLException {
        LocalDate jour = LocalDate.parse(date);
        return inserer("INSERT INTO recu_paie "
                + "(numero, date_paiement, periode_debut, periode_fin, total, id_ferme, id_agent_rh) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id",
            "FAI-" + numero,
            Date.valueOf(jour),
            Date.valueOf(jour.minusDays(1)),
            Date.valueOf(jour),
            new BigDecimal(total),
            idFerme,
            agentId);
    }

    private void insererLignePaie(int idRecu, int idOuvrier, String montant) throws SQLException {
        inserer("INSERT INTO ligne_paie "
                + "(jours_payes, salaire_journalier, montant, id_recu, id_ouvrier) VALUES (1, ?, ?, ?, ?)",
            new BigDecimal(montant), new BigDecimal(montant), idRecu, idOuvrier);
    }

    private int inserer(String sql, Object... valeurs) throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            for (int i = 0; i < valeurs.length; i++) {
                stmt.setObject(i + 1, valeurs[i]);
            }
            if (sql.contains("RETURNING id")) {
                try (var rs = stmt.executeQuery()) {
                    assertTrue(rs.next());
                    return rs.getInt(1);
                }
            }
            stmt.executeUpdate();
            return 0;
        }
    }

    private void executer(Connection conn, String sql, Object... valeurs) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            for (int i = 0; i < valeurs.length; i++) {
                stmt.setObject(i + 1, valeurs[i]);
            }
            stmt.executeUpdate();
        }
    }

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertNotNull(actual);
        assertEquals(0, new BigDecimal(expected).compareTo(actual));
    }
}
