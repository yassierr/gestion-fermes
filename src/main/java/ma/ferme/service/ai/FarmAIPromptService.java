package ma.ferme.service.ai;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

import ma.ferme.model.Utilisateur;

/**
 * Prépare le prompt système envoyé au modèle à chaque question.
 * <p>
 * Le texte fixe vient du fichier {@code /prompts/farm-ai-system-prompt.txt} (rôle, sécurité, calculs,
 * style). Il est lu une seule fois, puis complété à chaque demande par un court bloc de contexte :
 * date du jour, utilisateur connecté et unités de l'application. Le modèle ne connaît pas la date :
 * sans ce bloc, « ce mois » ou « cette année » seraient impossibles à interpréter.
 * </p>
 * <p>
 * Ce prompt est une aide, pas une protection : le mode lecture seule est imposé par le backend
 * (utilisateur PostgreSQL en lecture seule, outils prédéfinis), comme le rappelle le prompt lui-même.
 * </p>
 */
public class FarmAIPromptService {

    /** Chemin du prompt système dans les ressources (relatif à {@code src/main/resources}). */
    public static final String DEFAULT_RESOURCE = "/prompts/farm-ai-system-prompt.txt";

    private static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final String resource;
    private final Clock clock;
    private String promptDeBase; // chargé à la première utilisation

    /** Crée le service avec le prompt par défaut et l'horloge du système. */
    public FarmAIPromptService() {
        this(DEFAULT_RESOURCE, Clock.systemDefaultZone());
    }

    /**
     * Crée le service avec une ressource et une horloge données (utile pour les tests).
     *
     * @param resource chemin de la ressource du prompt, ex. {@code /prompts/farm-ai-system-prompt.txt}
     * @param clock    horloge qui fournit la date du jour
     */
    public FarmAIPromptService(String resource, Clock clock) {
        this.resource = Objects.requireNonNull(resource);
        this.clock = Objects.requireNonNull(clock);
    }

    /**
     * Assemble le prompt système complet pour l'utilisateur qui pose la question.
     *
     * @param acteur l'utilisateur connecté
     * @return le prompt de base suivi du bloc de contexte de la session
     * @throws IllegalStateException si le fichier du prompt est introuvable ou vide
     */
    public String getSystemPrompt(Utilisateur acteur) {
        Objects.requireNonNull(acteur, "L'utilisateur est obligatoire.");
        return chargerPromptDeBase().stripTrailing()
                + "\n\n9. Contexte de la session\n\n"
                + "-   Date du jour : " + LocalDate.now(clock).format(FORMAT_DATE) + ".\n"
                + "-   Utilisateur connecté : " + acteur.getNomComplet()
                + " (" + acteur.getRole().getLibelle() + ").\n"
                + "-   Unités de l'application : montants en dirhams (MAD), poids en kg, surfaces en m², "
                + "dates au format jj/mm/aaaa.\n";
    }

    /** Lit le prompt une seule fois ; synchronisé car le service est appelé depuis un thread de fond. */
    private synchronized String chargerPromptDeBase() {
        if (promptDeBase == null) {
            try (InputStream in = FarmAIPromptService.class.getResourceAsStream(resource)) {
                if (in == null) {
                    throw new IllegalStateException("Prompt système introuvable : " + resource);
                }
                String texte = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                if (texte.isBlank()) {
                    throw new IllegalStateException("Prompt système vide : " + resource);
                }
                promptDeBase = texte;
            } catch (IOException e) {
                throw new IllegalStateException("Impossible de lire le prompt système : " + resource, e);
            }
        }
        return promptDeBase;
    }
}
