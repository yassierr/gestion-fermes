package ma.ferme.service.ai;

import java.time.LocalDate;
import java.util.List;
import ma.ferme.dao.DaoException;
import ma.ferme.dao.ai.FarmAIReadOnlyDao;
import ma.ferme.dto.ai.FarmAIFinancialDTO;
import ma.ferme.dto.ai.FarmAIProductionDTO;
import ma.ferme.dto.ai.FarmAISalesDTO;
import ma.ferme.dto.ai.FarmAIStockDTO;
import ma.ferme.model.enums.RoleUtilisateur;
import ma.ferme.security.Session;

public class FarmAIReadOnlyService {

    private final FarmAIReadOnlyDao dao;

    public FarmAIReadOnlyService() {
        this(new FarmAIReadOnlyDao());
    }

    public FarmAIReadOnlyService(FarmAIReadOnlyDao dao) {
        this.dao = dao;
    }

    private void verifierAccesAdmin() {
        if (!Session.estConnecte() || !RoleUtilisateur.ADMIN.name().equals(Session.getRole())) {
            throw new SecurityException("Accès refusé : l'assistant IA est réservé aux administrateurs.");
        }
    }

    private void validerPeriode(LocalDate debut, LocalDate fin) {
        if (debut != null && fin != null && debut.isAfter(fin)) {
            throw new IllegalArgumentException("La date de début ne peut pas être postérieure à la date de fin.");
        }
    }

    public List<FarmAIStockDTO> getStockParFerme(Integer idFerme) throws DaoException {
        verifierAccesAdmin();
        return dao.findStockByFerme(idFerme);
    }

    public List<FarmAISalesDTO> getVentesParFerme(Integer idFerme, LocalDate debut, LocalDate fin) throws DaoException {
        verifierAccesAdmin();
        validerPeriode(debut, fin);
        return dao.findSalesByFerme(idFerme, debut, fin);
    }

    public List<FarmAIProductionDTO> getProductionParFerme(Integer idFerme, LocalDate debut, LocalDate fin) throws DaoException {
        verifierAccesAdmin();
        validerPeriode(debut, fin);
        return dao.findProductionByFerme(idFerme, debut, fin);
    }

    public List<FarmAIFinancialDTO> getBilanFinancier(Integer idFerme, Integer annee) throws DaoException {
        verifierAccesAdmin();
        int anneeCible = (annee != null && annee > 2000) ? annee : LocalDate.now().getYear();
        return dao.findFinancialSummary(idFerme, anneeCible);
    }

    public long getNombreClientsInscrits() throws DaoException {
        verifierAccesAdmin();
        return dao.countRegisteredClients();
    }

    public long getNombreClientsAcheteursUniques(Integer idFerme) throws DaoException {
        verifierAccesAdmin();
        return dao.countUniquePurchasingClients(idFerme);
    }
}