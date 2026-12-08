package ma.ferme.controller.admin;

import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextFormatter;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import ma.ferme.config.AIConfig;
import ma.ferme.model.Utilisateur;
import ma.ferme.dao.UtilisateurDao;
import ma.ferme.security.Session;
import ma.ferme.service.ai.FarmAIAgentService;
import ma.ferme.service.ai.FarmAIContextManager;
import ma.ferme.service.ai.FarmAIPromptService;
import ma.ferme.service.ai.FarmAIToolExecutor;
import ma.ferme.service.ai.FarmAIToolRegistry;
import ma.ferme.service.ai.FarmAIUsageManager;
import ma.ferme.service.ai.provider.AIProvider;
import ma.ferme.service.ai.provider.AIProviderException;
import ma.ferme.service.ai.provider.AIProviderFactory;
import ma.ferme.util.ChatMarkdown;

/**
 * Contrôleur de l'assistant IA « FarmAI » de l'administrateur : une interface de chat.
 * <p>
 * L'appel au modèle est bloquant (réseau + outils SQL en lecture seule) : il est exécuté dans un
 * {@link Task} sur un thread d'arrière-plan, jamais sur le thread JavaFX. Les bulles de chat sont
 * ajoutées dans {@code onSucceeded} / {@code onFailed}, qui s'exécutent sur le thread JavaFX.
 * Une seule question est traitée à la fois : la saisie est désactivée tant que la réponse n'est pas arrivée.
 * </p>
 * <p>
 * Le code ne décide rien de la sécurité : {@link FarmAIAgentService} vérifie que l'utilisateur est un
 * administrateur actif et borne les outils ; le contrôleur recharge l'utilisateur depuis la base à chaque
 * question pour que ce contrôle porte sur l'état réel du compte.
 * </p>
 *
 * @version 1.0
 */
public class FarmAIController {

    private static final Logger LOG = Logger.getLogger(FarmAIController.class.getName());

    /** Même limite que {@code FarmAIAgentService.MAX_QUESTION_LENGTH}. */
    private static final int MAX_QUESTION_LENGTH = 2000;
    /** Plafond de tokens par session (protège le quota OpenRouter). */
    private static final long TOKEN_LIMIT = 200_000;
    /** Largeur maximale d'une bulle, en part de la largeur de la zone de messages. */
    private static final double BUBBLE_WIDTH_RATIO = 0.72;

    private static final String WELCOME = "Bonjour ! Je suis FarmAI, votre assistant en lecture seule. "
            + "Je peux analyser le stock, les ventes, la production et le bilan financier de vos fermes. "
            + "Posez-moi une question ou choisissez une suggestion ci-dessous.";

    @FXML private ScrollPane messagesScroll;
    @FXML private VBox messagesBox;
    @FXML private TextArea txtQuestion;
    @FXML private Button btnSend;
    @FXML private Button btnNewConversation;
    @FXML private Label lblUsage;
    @FXML private Label lblCounter;
    @FXML private Label lblConfigWarning;
    @FXML private HBox suggestionsBox;

    private final UtilisateurDao utilisateurDao = new UtilisateurDao();
    private final FarmAIUsageManager usageManager = new FarmAIUsageManager(TOKEN_LIMIT);

    /** {@code null} si l'assistant n'est pas configuré (clé API absente). */
    private FarmAIAgentService agent;
    private HBox typingRow;
    private boolean enCours;

    @FXML
    public void initialize() {
        // Défilement automatique vers la dernière bulle.
        messagesBox.heightProperty().addListener((obs, ancien, nouveau) -> messagesScroll.setVvalue(1.0));

        // Limite de saisie + compteur.
        txtQuestion.setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().length() <= MAX_QUESTION_LENGTH ? change : null));
        txtQuestion.textProperty().addListener((obs, ancien, nouveau) -> {
            lblCounter.setText(nouveau.length() + " / " + MAX_QUESTION_LENGTH);
            majEtatBoutons();
        });
        // Entrée = envoyer ; Maj+Entrée = retour à la ligne.
        txtQuestion.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                event.consume();
                if (event.isShiftDown()) {
                    txtQuestion.insertText(txtQuestion.getCaretPosition(), "\n");
                } else {
                    envoyer();
                }
            }
        });
        lblCounter.setText("0 / " + MAX_QUESTION_LENGTH);

        creerAgent();
        afficherMessageBienvenue();
        majUsage();
        majEtatBoutons();
    }

    // ------------------------------------------------------------------
    // Actions FXML
    // ------------------------------------------------------------------

    @FXML
    public void envoyer() {
        if (agent == null || enCours) {
            return;
        }
        String question = txtQuestion.getText() == null ? "" : txtQuestion.getText().strip();
        if (question.isEmpty()) {
            return;
        }
        if (usageManager.isLimiteAtteinte()) {
            ajouterBulleSysteme("La limite de consommation de la session est atteinte. "
                    + "Fermez puis rouvrez l'application pour continuer.");
            return;
        }

        ajouterBulle(question, Auteur.UTILISATEUR);
        txtQuestion.clear();
        suggestionsBox.setVisible(false);
        suggestionsBox.setManaged(false);
        setEnCours(true);

        final int idUtilisateur = Session.getIdUtilisateur();
        Task<String> tache = new Task<>() {
            @Override
            protected String call() throws Exception {
                // Rechargé depuis la base : le rôle et l'état « actif » sont ceux du compte réel.
                Optional<Utilisateur> acteur = utilisateurDao.findById(idUtilisateur);
                return agent.poserQuestion(acteur.orElse(null), question);
            }
        };
        tache.setOnSucceeded(e -> {
            setEnCours(false);
            ajouterBulle(tache.getValue(), Auteur.ASSISTANT);
            majUsage();
        });
        tache.setOnFailed(e -> {
            setEnCours(false);
            ajouterBulleErreur(messageErreur(tache.getException()));
            majUsage();
        });

        Thread fil = new Thread(tache, "farm-ai-chat");
        fil.setDaemon(true);
        fil.start();
    }

    @FXML
    public void nouvelleConversation() {
        if (enCours || agent == null) {
            return;
        }
        agent.reinitialiserConversation();
        messagesBox.getChildren().clear();
        suggestionsBox.setVisible(true);
        suggestionsBox.setManaged(true);
        afficherMessageBienvenue();
        txtQuestion.requestFocus();
    }

    // ------------------------------------------------------------------
    // Initialisation de l'agent
    // ------------------------------------------------------------------

    private void creerAgent() {
        try {
            AIProvider provider = AIProviderFactory.create();
            FarmAIToolRegistry registre = new FarmAIToolRegistry();
            FarmAIToolExecutor executeur = new FarmAIToolExecutor();
            agent = new FarmAIAgentService(provider, new FarmAIPromptService(), new FarmAIContextManager(),
                    registre::getToolSchemas, executeur::execute, usageManager::enregistrer,
                    AIConfig.getMaxToolIterations());
            lblConfigWarning.setVisible(false);
            lblConfigWarning.setManaged(false);
        } catch (AIProviderException | RuntimeException e) {
            LOG.log(Level.WARNING, "Assistant FarmAI indisponible", e);
            agent = null;
            lblConfigWarning.setText(e.getMessage());
            lblConfigWarning.setVisible(true);
            lblConfigWarning.setManaged(true);
        }
    }

    // ------------------------------------------------------------------
    // Affichage des bulles
    // ------------------------------------------------------------------

    private enum Auteur { UTILISATEUR, ASSISTANT }

    private void afficherMessageBienvenue() {
        ajouterBulle(WELCOME, Auteur.ASSISTANT);
    }

    private void ajouterBulle(String texte, Auteur auteur) {
        boolean utilisateur = auteur == Auteur.UTILISATEUR;
        // Seules les réponses de l'assistant sont rendues en Markdown (tableaux, gras, listes).
        ajouterLigne(texte, utilisateur ? "ai-bubble-user" : "ai-bubble-assistant",
                utilisateur ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT, utilisateur ? null : "FarmAI", !utilisateur);
    }

    private void ajouterBulleErreur(String texte) {
        ajouterLigne(texte, "ai-bubble-error", Pos.CENTER_LEFT, "FarmAI", false);
    }

    private void ajouterBulleSysteme(String texte) {
        ajouterLigne(texte, "ai-bubble-system", Pos.CENTER, null, false);
    }

    private void ajouterLigne(String texte, String styleBulle, Pos alignement, String nomAuteur, boolean markdown) {
        Region contenu;
        if (markdown) {
            contenu = ChatMarkdown.render(texte);
        } else {
            Label label = new Label(texte);
            label.setWrapText(true);
            contenu = label;
        }
        contenu.getStyleClass().addAll("ai-bubble", styleBulle);
        contenu.maxWidthProperty().bind(messagesScroll.widthProperty().multiply(BUBBLE_WIDTH_RATIO));
        // « Copier » copie le texte d'origine (avec le Markdown), pratique pour coller un tableau ailleurs.
        ContextMenu menu = menuCopier(texte);
        Region cible = contenu;
        contenu.setOnContextMenuRequested(e -> menu.show(cible, e.getScreenX(), e.getScreenY()));

        VBox colonne = new VBox(3);
        colonne.setAlignment(alignement);
        if (nomAuteur != null) {
            Label nom = new Label(nomAuteur);
            nom.getStyleClass().add("ai-author");
            colonne.getChildren().add(nom);
        }
        colonne.getChildren().add(contenu);

        HBox ligne = new HBox(colonne);
        ligne.setAlignment(alignement);
        ligne.getStyleClass().add("ai-row");
        // Les bulles s'insèrent avant l'indicateur « en train d'écrire » s'il est affiché.
        if (typingRow != null && messagesBox.getChildren().contains(typingRow)) {
            messagesBox.getChildren().add(messagesBox.getChildren().indexOf(typingRow), ligne);
        } else {
            messagesBox.getChildren().add(ligne);
        }
    }

    private static ContextMenu menuCopier(String texte) {
        MenuItem copier = new MenuItem("Copier");
        copier.setOnAction(e -> {
            ClipboardContent contenu = new ClipboardContent();
            contenu.putString(texte);
            Clipboard.getSystemClipboard().setContent(contenu);
        });
        return new ContextMenu(copier);
    }

    private void afficherIndicateurEcriture() {
        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setPrefSize(16, 16);
        spinner.setMaxSize(16, 16);
        Label texte = new Label("FarmAI analyse vos données…");
        texte.getStyleClass().add("ai-typing-text");
        HBox bulle = new HBox(8, spinner, texte);
        bulle.setAlignment(Pos.CENTER_LEFT);
        bulle.getStyleClass().addAll("ai-bubble", "ai-bubble-typing");
        typingRow = new HBox(bulle);
        typingRow.setAlignment(Pos.CENTER_LEFT);
        typingRow.getStyleClass().add("ai-row");
        messagesBox.getChildren().add(typingRow);
    }

    private void retirerIndicateurEcriture() {
        if (typingRow != null) {
            messagesBox.getChildren().remove(typingRow);
            typingRow = null;
        }
    }

    // ------------------------------------------------------------------
    // État de l'interface
    // ------------------------------------------------------------------

    private void setEnCours(boolean valeur) {
        enCours = valeur;
        if (valeur) {
            afficherIndicateurEcriture();
        } else {
            retirerIndicateurEcriture();
        }
        txtQuestion.setDisable(valeur || agent == null);
        majEtatBoutons();
        if (!valeur && agent != null) {
            txtQuestion.requestFocus();
        }
    }

    private void majEtatBoutons() {
        boolean saisieVide = txtQuestion.getText() == null || txtQuestion.getText().isBlank();
        btnSend.setDisable(agent == null || enCours || saisieVide);
        btnNewConversation.setDisable(agent == null || enCours);
        txtQuestion.setDisable(agent == null || enCours);
        for (var noeud : suggestionsBox.getChildren()) {
            noeud.setDisable(agent == null || enCours);
        }
    }

    private void majUsage() {
        long total = usageManager.getTokensTotal();
        lblUsage.setText("Tokens : " + total + " / " + TOKEN_LIMIT);
        lblUsage.getStyleClass().removeAll("ai-usage-warning", "ai-usage-limit");
        if (usageManager.isLimiteAtteinte()) {
            lblUsage.getStyleClass().add("ai-usage-limit");
        } else if (usageManager.isProcheDeLaLimite()) {
            lblUsage.getStyleClass().add("ai-usage-warning");
        }
    }

    /** Clic sur une suggestion : la question est posée directement. */
    @FXML
    public void onSuggestion(javafx.event.ActionEvent event) {
        if (event.getSource() instanceof Button bouton && !enCours) {
            txtQuestion.setText(bouton.getText());
            envoyer();
        }
    }

    /** Transforme une exception en message lisible ; aucun détail technique n'est montré. */
    private static String messageErreur(Throwable erreur) {
        if (erreur instanceof SecurityException || erreur instanceof IllegalArgumentException
                || erreur instanceof AIProviderException) {
            if (erreur instanceof AIProviderException ex) {
                return switch (ex.getHttpStatus()) {
                    case 401, 403 -> "La clé API OpenRouter est refusée. Vérifiez la configuration.";
                    case 429 -> "Le quota du modèle est atteint. Réessayez dans quelques instants.";
                    default -> ex.getMessage();
                };
            }
            return erreur.getMessage();
        }
        LOG.log(Level.WARNING, "Erreur inattendue de l'assistant FarmAI", erreur);
        return "Une erreur inattendue est survenue. Réessayez ou reformulez votre question.";
    }
}