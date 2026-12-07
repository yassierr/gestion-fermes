package ma.ferme.dao.ai;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import ma.ferme.config.AIConfig;
import ma.ferme.dao.DaoException;
import ma.ferme.dto.ai.FarmAIFinancialDTO;
import ma.ferme.dto.ai.FarmAIProductionDTO;
import ma.ferme.dto.ai.FarmAISalesDTO;
import ma.ferme.dto.ai.FarmAIStockDTO;

public class FarmAIReadOnlyDao {

    @FunctionalInterface
    public interface ConnectionSupplier {
        Connection get() throws SQLException;
    }

    private final ConnectionSupplier connectionSupplier;

    public FarmAIReadOnlyDao() {
        this(AIConfig::getReadOnlyConnection);
    }

    public FarmAIReadOnlyDao(ConnectionSupplier connectionSupplier) {
        this.connectionSupplier = connectionSupplier;
    }

    private Connection openReadOnlyConnection() throws SQLException {
        Connection conn = connectionSupplier.get();
        conn.setReadOnly(true);
        return conn;
    }
    public List<FarmAIStockDTO> findStockByFerme(Integer idFerme) throws DaoException {
        String sql = """
            SELECT f.id AS id_ferme,
                   f.nom AS nom_ferme,
                   COALESCE(r.total_recolte, 0) AS total_recolte_kg,
                   COALESCE(v.total_vendu, 0) AS total_vendu_kg,
                   COALESCE(r.total_recolte, 0) - COALESCE(v.total_vendu, 0) AS stock_disponible_kg
            FROM ferme f
            LEFT JOIN (
                SELECT id_ferme, SUM(poids_kg) AS total_recolte
                FROM recolte
                GROUP BY id_ferme
            ) r ON r.id_ferme = f.id
            LEFT JOIN (
                SELECT id_ferme, SUM(quantite_kg) AS total_vendu
                FROM vente
                GROUP BY id_ferme
            ) v ON v.id_ferme = f.id
            WHERE (? IS NULL OR f.id = ?)
            ORDER BY f.nom
            """;

        List<FarmAIStockDTO> results = new ArrayList<>();
        try (Connection conn = openReadOnlyConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, idFerme);
            ps.setObject(2, idFerme);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(new FarmAIStockDTO(
                        rs.getInt("id_ferme"),
                        rs.getString("nom_ferme"),
                        rs.getBigDecimal("total_recolte_kg"),
                        rs.getBigDecimal("total_vendu_kg"),
                        rs.getBigDecimal("stock_disponible_kg")
                    ));
                }
            }
            return results;
        } catch (SQLException e) {
            throw new DaoException("Erreur lecture stock IA : " + e.getMessage(), e);
        }
    }

    public List<FarmAISalesDTO> findSalesByFerme(Integer idFerme, LocalDate debut, LocalDate fin) throws DaoException {
        String sql = """
            SELECT f.id AS id_ferme,
                   f.nom AS nom_ferme,
                   COUNT(v.id) AS nombre_ventes,
                   COALESCE(SUM(v.montant_total), 0) AS chiffre_affaires_mad,
                   COALESCE(SUM(CASE WHEN v.statut_paiement <> 'PAYEE' THEN v.montant_total ELSE 0 END), 0) AS creances_mad
            FROM ferme f
            LEFT JOIN vente v ON v.id_ferme = f.id
                AND (? IS NULL OR v.date_vente >= ?)
                AND (? IS NULL OR v.date_vente <= ?)
            WHERE (? IS NULL OR f.id = ?)
            GROUP BY f.id, f.nom
            ORDER BY f.nom
            """;

        List<FarmAISalesDTO> results = new ArrayList<>();
        try (Connection conn = openReadOnlyConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            Date sqlDebut = debut != null ? Date.valueOf(debut) : null;
            Date sqlFin = fin != null ? Date.valueOf(fin) : null;
            ps.setDate(1, sqlDebut);
            ps.setDate(2, sqlDebut);
            ps.setDate(3, sqlFin);
            ps.setDate(4, sqlFin);
            ps.setObject(5, idFerme);
            ps.setObject(6, idFerme);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(new FarmAISalesDTO(
                        rs.getInt("id_ferme"),
                        rs.getString("nom_ferme"),
                        rs.getLong("nombre_ventes"),
                        rs.getBigDecimal("chiffre_affaires_mad"),
                        rs.getBigDecimal("creances_mad")
                    ));
                }
            }
            return results;
        } catch (SQLException e) {
            throw new DaoException("Erreur lecture ventes IA : " + e.getMessage(), e);
        }
    }

    public List<FarmAIProductionDTO> findProductionByFerme(Integer idFerme, LocalDate debut, LocalDate fin) throws DaoException {
        String sql = """
            SELECT f.id AS id_ferme,
                   f.nom AS nom_ferme,
                   COALESCE(r.variete, 'Non spécifiée') AS variete,
                   COUNT(DISTINCT s.id) AS nombre_serres,
                   COALESCE(SUM(r.poids_kg), 0) AS poids_total_kg
            FROM ferme f
            LEFT JOIN serre s ON s.id_ferme = f.id
            LEFT JOIN recolte r ON r.id_ferme = f.id
                AND (? IS NULL OR CAST(r.date_recolte AS DATE) >= ?)
                AND (? IS NULL OR CAST(r.date_recolte AS DATE) <= ?)
            WHERE (? IS NULL OR f.id = ?)
            GROUP BY f.id, f.nom, r.variete
            ORDER BY f.nom, poids_total_kg DESC
            """;

        List<FarmAIProductionDTO> results = new ArrayList<>();
        try (Connection conn = openReadOnlyConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            Date sqlDebut = debut != null ? Date.valueOf(debut) : null;
            Date sqlFin = fin != null ? Date.valueOf(fin) : null;
            ps.setDate(1, sqlDebut);
            ps.setDate(2, sqlDebut);
            ps.setDate(3, sqlFin);
            ps.setDate(4, sqlFin);
            ps.setObject(5, idFerme);
            ps.setObject(6, idFerme);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(new FarmAIProductionDTO(
                        rs.getInt("id_ferme"),
                        rs.getString("nom_ferme"),
                        rs.getString("variete"),
                        rs.getInt("nombre_serres"),
                        rs.getBigDecimal("poids_total_kg")
                    ));
                }
            }
            return results;
        } catch (SQLException e) {
            throw new DaoException("Erreur lecture production IA : " + e.getMessage(), e);
        }
    }

    public List<FarmAIFinancialDTO> findFinancialSummary(Integer idFerme, int annee) throws DaoException {
        String sql = """
            SELECT f.id AS id_ferme,
                   f.nom AS nom_ferme,
                   COALESCE(v.revenus, 0) AS revenus_mad,
                   COALESCE(d.depenses, 0) AS depenses_mad,
                   COALESCE(p.salaires, 0) AS salaires_mad,
                   COALESCE(v.revenus, 0) - (COALESCE(d.depenses, 0) + COALESCE(p.salaires, 0)) AS benefice_net_mad
            FROM ferme f
            LEFT JOIN (
                SELECT id_ferme, SUM(montant_total) AS revenus
                FROM vente
                WHERE EXTRACT(YEAR FROM date_vente) = ?
                GROUP BY id_ferme
            ) v ON v.id_ferme = f.id
            LEFT JOIN (
                SELECT id_ferme, SUM(montant) AS depenses
                FROM depense
                WHERE EXTRACT(YEAR FROM date_depense) = ?
                GROUP BY id_ferme
            ) d ON d.id_ferme = f.id
            LEFT JOIN (
                SELECT o.id_ferme, SUM(rp.montant_net) AS salaires
                FROM recu_paie rp
                JOIN ouvrier o ON o.id = rp.id_ouvrier
                WHERE EXTRACT(YEAR FROM rp.date_paiement) = ?
                GROUP BY o.id_ferme
            ) p ON p.id_ferme = f.id
            WHERE (? IS NULL OR f.id = ?)
            ORDER BY f.nom
            """;

        List<FarmAIFinancialDTO> results = new ArrayList<>();
        try (Connection conn = openReadOnlyConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, annee);
            ps.setInt(2, annee);
            ps.setInt(3, annee);
            ps.setObject(4, idFerme);
            ps.setObject(5, idFerme);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    BigDecimal revenus = rs.getBigDecimal("revenus_mad");
                    BigDecimal depenses = rs.getBigDecimal("depenses_mad");
                    BigDecimal salaires = rs.getBigDecimal("salaires_mad");
                    BigDecimal net = rs.getBigDecimal("benefice_net_mad");
                    results.add(new FarmAIFinancialDTO(
                        rs.getInt("id_ferme"),
                        rs.getString("nom_ferme"),
                        revenus,
                        depenses,
                        salaires,
                        net
                    ));
                }
            }
            return results;
        } catch (SQLException e) {
            throw new DaoException("Erreur lecture bilan financier IA : " + e.getMessage(), e);
        }
    }
}