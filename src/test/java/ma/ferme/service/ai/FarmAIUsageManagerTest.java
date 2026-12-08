package ma.ferme.service.ai;

import static org.junit.jupiter.api.Assertions.*;

import ma.ferme.model.ai.AIUsage;
import org.junit.jupiter.api.Test;

/** Tests de {@link FarmAIUsageManager}. */
class FarmAIUsageManagerTest {

    @Test
    void cumuleLesTokensDeChaqueAppel() {
        FarmAIUsageManager m = new FarmAIUsageManager();
        m.enregistrer(new AIUsage(100, 20, 120));
        m.enregistrer(new AIUsage(50, 30, 80));

        assertEquals(150, m.getTokensPrompt());
        assertEquals(50, m.getTokensCompletion());
        assertEquals(200, m.getTokensTotal());
        assertEquals(2, m.getNombreAppels());
    }

    @Test
    void ignoreUneConsommationNull() {
        FarmAIUsageManager m = new FarmAIUsageManager();
        m.enregistrer(null);

        assertEquals(0, m.getTokensTotal());
        assertEquals(0, m.getNombreAppels());
    }

    @Test
    void reinitialiserRemetTousLesCompteursAZero() {
        FarmAIUsageManager m = new FarmAIUsageManager();
        m.enregistrer(new AIUsage(10, 5, 15));
        m.reinitialiser();

        assertEquals(0, m.getTokensPrompt());
        assertEquals(0, m.getTokensCompletion());
        assertEquals(0, m.getTokensTotal());
        assertEquals(0, m.getNombreAppels());
    }

    @Test
    void sansLimiteLaLimiteNEstJamaisAtteinte() {
        FarmAIUsageManager m = new FarmAIUsageManager();
        m.enregistrer(new AIUsage(1_000_000, 1_000_000, 2_000_000));

        assertFalse(m.isLimiteAtteinte());
        assertFalse(m.isProcheDeLaLimite());
        assertEquals(0, m.getPourcentageUtilise());
    }

    @Test
    void avecLimiteDetecteLApprocheEtLAtteinte() {
        FarmAIUsageManager m = new FarmAIUsageManager(1000);

        m.enregistrer(new AIUsage(500, 200, 700));
        assertFalse(m.isProcheDeLaLimite());
        assertFalse(m.isLimiteAtteinte());
        assertEquals(70, m.getPourcentageUtilise());

        m.enregistrer(new AIUsage(80, 20, 100));
        assertTrue(m.isProcheDeLaLimite());
        assertFalse(m.isLimiteAtteinte());

        m.enregistrer(new AIUsage(150, 50, 200));
        assertTrue(m.isLimiteAtteinte());
        assertFalse(m.isProcheDeLaLimite());
        assertEquals(100, m.getPourcentageUtilise());
    }

    @Test
    void refuseUneLimiteNegative() {
        assertThrows(IllegalArgumentException.class, () -> new FarmAIUsageManager(-1));
    }
}