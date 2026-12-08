package ma.ferme.util;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javafx.geometry.Pos;
import javafx.scene.control.Separator;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;
import javafx.scene.text.TextFlow;

/**
 * Transforme la réponse Markdown d'un modèle en éléments JavaFX pour les bulles de chat.
 * <p>
 * Éléments gérés : paragraphes, titres ({@code #}), listes à puces ({@code - * •}), listes numérotées,
 * séparateurs ({@code ---}), tableaux ({@code | a | b |}), gras ({@code **x**}) et code en ligne
 * ({@code `x`}). Tout le reste est affiché comme texte brut : le rendu ne lève jamais d'exception
 * pour un Markdown mal formé.
 * </p>
 * <p>
 * Le style vient de {@code farm-ai.css} (classes {@code ai-md-*}). À appeler depuis le thread JavaFX.
 * </p>
 */
public final class ChatMarkdown {

    private static final Pattern TABLE_SEPARATOR =
            Pattern.compile("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$");
    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.+)$");
    private static final Pattern BULLET = Pattern.compile("^\\s*[-*•]\\s+(.+)$");
    private static final Pattern NUMBERED = Pattern.compile("^\\s*(\\d+)[.)]\\s+(.+)$");
    private static final Pattern RULE = Pattern.compile("^\\s*(-{3,}|\\*{3,})\\s*$");
    private static final Pattern NUMERIC = Pattern.compile(
            "^[+-]?[\\d\\s.,\\u00A0]+(\\s?(kg|MAD|DH|%|m²))?$", Pattern.CASE_INSENSITIVE);

    private ChatMarkdown() {
    }

    /** Construit le contenu d'une bulle à partir d'un texte Markdown. */
    public static VBox render(String markdown) {
        VBox box = new VBox(6);
        box.getStyleClass().add("ai-md");
        String[] lines = (markdown == null ? "" : markdown).strip().split("\\R", -1);
        List<String> paragraphe = new ArrayList<>();

        int i = 0;
        while (i < lines.length) {
            String ligne = lines[i];
            String t = ligne.strip();

            if (t.isEmpty()) {
                vider(box, paragraphe);
                i++;
                continue;
            }
            if (t.startsWith("|") && i + 1 < lines.length && TABLE_SEPARATOR.matcher(lines[i + 1]).matches()) {
                vider(box, paragraphe);
                List<List<String>> rows = new ArrayList<>();
                rows.add(cellules(t));
                i += 2;
                while (i < lines.length && lines[i].strip().startsWith("|")) {
                    rows.add(cellules(lines[i]));
                    i++;
                }
                box.getChildren().add(tableau(rows));
                continue;
            }
            if (RULE.matcher(t).matches()) {
                vider(box, paragraphe);
                box.getChildren().add(new Separator());
                i++;
                continue;
            }
            Matcher m = HEADING.matcher(t);
            if (m.matches()) {
                vider(box, paragraphe);
                box.getChildren().add(flux(m.group(2), "ai-md-heading"));
                i++;
                continue;
            }
            m = BULLET.matcher(ligne);
            if (m.matches()) {
                vider(box, paragraphe);
                box.getChildren().add(element("•", m.group(1)));
                i++;
                continue;
            }
            m = NUMBERED.matcher(ligne);
            if (m.matches()) {
                vider(box, paragraphe);
                box.getChildren().add(element(m.group(1) + ".", m.group(2)));
                i++;
                continue;
            }
            paragraphe.add(t);
            i++;
        }
        vider(box, paragraphe);
        return box;
    }

    // ------------------------------------------------------------------
    // Blocs
    // ------------------------------------------------------------------

    private static void vider(VBox box, List<String> paragraphe) {
        if (!paragraphe.isEmpty()) {
            box.getChildren().add(flux(String.join("\n", paragraphe), null));
            paragraphe.clear();
        }
    }

    private static HBox element(String marqueur, String texte) {
        Text puce = new Text(marqueur);
        puce.getStyleClass().addAll("ai-md-text", "ai-md-bullet");
        TextFlow contenu = flux(texte, null);
        HBox.setHgrow(contenu, Priority.ALWAYS);
        HBox ligne = new HBox(6, puce, contenu);
        ligne.setAlignment(Pos.TOP_LEFT);
        ligne.getStyleClass().add("ai-md-item");
        return ligne;
    }

    private static GridPane tableau(List<List<String>> rows) {
        int colonnes = rows.stream().mapToInt(List::size).max().orElse(1);

        // Une colonne est numérique si toutes ses cellules (hors en-tête) ressemblent à un nombre.
        boolean[] numerique = new boolean[colonnes];
        for (int c = 0; c < colonnes; c++) {
            boolean tout = rows.size() > 1;
            for (int r = 1; r < rows.size() && tout; r++) {
                tout = NUMERIC.matcher(sansGras(valeur(rows.get(r), c))).matches();
            }
            numerique[c] = tout;
        }

        GridPane grille = new GridPane();
        grille.getStyleClass().add("ai-md-table");
        for (int c = 0; c < colonnes; c++) {
            ColumnConstraints contrainte = new ColumnConstraints();
            contrainte.setHgrow(Priority.SOMETIMES);
            grille.getColumnConstraints().add(contrainte);
        }
        for (int r = 0; r < rows.size(); r++) {
            for (int c = 0; c < colonnes; c++) {
                boolean entete = r == 0;
                TextFlow cellule = flux(valeur(rows.get(r), c), entete ? "ai-md-bold" : null);
                cellule.getStyleClass().add("ai-md-cell");
                if (entete) {
                    cellule.getStyleClass().add("ai-md-cell-header");
                } else if (r % 2 == 0) {
                    cellule.getStyleClass().add("ai-md-cell-alt");
                }
                if (numerique[c]) {
                    cellule.setTextAlignment(TextAlignment.RIGHT);
                }
                GridPane.setHgrow(cellule, Priority.SOMETIMES);
                grille.add(cellule, c, r);
            }
        }
        return grille;
    }

    private static List<String> cellules(String ligne) {
        String s = ligne.strip();
        if (s.startsWith("|")) {
            s = s.substring(1);
        }
        if (s.endsWith("|")) {
            s = s.substring(0, s.length() - 1);
        }
        List<String> cellules = new ArrayList<>();
        for (String partie : s.split("\\|", -1)) {
            cellules.add(partie.strip());
        }
        return cellules;
    }

    private static String valeur(List<String> ligne, int colonne) {
        return colonne < ligne.size() ? ligne.get(colonne) : "";
    }

    private static String sansGras(String s) {
        return s.replace("**", "").strip();
    }

    // ------------------------------------------------------------------
    // Texte en ligne : **gras** et `code`
    // ------------------------------------------------------------------

    private static TextFlow flux(String texte, String classeDeBase) {
        TextFlow flux = new TextFlow();
        flux.getChildren().addAll(enLigne(texte, classeDeBase));
        flux.setMinWidth(0);
        return flux;
    }

    private static List<Text> enLigne(String s, String classeDeBase) {
        List<Text> sortie = new ArrayList<>();
        StringBuilder tampon = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            if (s.startsWith("**", i)) {
                int fin = s.indexOf("**", i + 2);
                if (fin > i + 2) {
                    ajouter(sortie, tampon, classeDeBase);
                    sortie.add(texte(s.substring(i + 2, fin), classeDeBase, "ai-md-bold"));
                    i = fin + 2;
                    continue;
                }
            }
            if (s.charAt(i) == '`') {
                int fin = s.indexOf('`', i + 1);
                if (fin > i + 1) {
                    ajouter(sortie, tampon, classeDeBase);
                    sortie.add(texte(s.substring(i + 1, fin), classeDeBase, "ai-md-code"));
                    i = fin + 1;
                    continue;
                }
            }
            tampon.append(s.charAt(i));
            i++;
        }
        ajouter(sortie, tampon, classeDeBase);
        return sortie;
    }

    private static void ajouter(List<Text> sortie, StringBuilder tampon, String classeDeBase) {
        if (tampon.length() > 0) {
            sortie.add(texte(tampon.toString(), classeDeBase, null));
            tampon.setLength(0);
        }
    }

    private static Text texte(String contenu, String classeDeBase, String classeSupplementaire) {
        Text t = new Text(contenu);
        t.getStyleClass().add("ai-md-text");
        if (classeDeBase != null) {
            t.getStyleClass().add(classeDeBase);
        }
        if (classeSupplementaire != null) {
            t.getStyleClass().add(classeSupplementaire);
        }
        return t;
    }
}
