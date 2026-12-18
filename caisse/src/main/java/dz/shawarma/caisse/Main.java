package dz.shawarma.caisse;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Caisse Shawarma +213 V2 — phases 1+2.
 * Vente (4 categories), journal, produits, stock/recettes, rapports,
 * sauvegarde automatique, reglages, calculatrice. 100 % hors ligne.
 * Lancement : java -Xmx512m --module-path <javafx>/lib --add-modules javafx.controls
 *             -cp classes:lib/sqlite-jdbc.jar dz.shawarma.caisse.Main
 * Test sans interface : ... Main --selftest [dossier]
 */
public class Main extends Application {
    private Db db;
    private Stage stage;
    private Scene scene;
    private BorderPane root;
    private Label clockLabel, userLabel;
    private TextField searchField;
    private String currentUser = "Vendeur 1";
    private boolean isAdmin = true; // PIN desactive par defaut : acces complet local
    private int currentCategory = 0;
    private final LinkedHashMap<Integer, Db.Ligne> ticket = new LinkedHashMap<>();
    private final Map<Integer, Db.Produit> ticketProducts = new HashMap<>();
    private VBox ticketBox;
    private TextField recuField;
    private Label totalLabel, monnaieLabel;
    private GridPane grid;
    private ScrollPane gridScroll;
    private final List<VBox> tileNodes = new ArrayList<>();
    private final List<ImageView> tileImages = new ArrayList<>();
    private final List<Db.Produit> tileProducts = new ArrayList<>();
    private int selectedTile = 0; // tuile selectionnee au clavier (ecran vente)
    private Stage calcStage;
    private int remiseMontant = 0; private String remiseDetail;
    private Label remiseLabel; private Button attenteBtn;
    private final List<Button> catButtons = new ArrayList<>();
    private final List<Button> sideButtons = new ArrayList<>();
    private String currentScreen = "vente";

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && "--selftest".equals(args[0])) {
            File dir = args.length > 1 ? new File(args[1])
                    : Files.createTempDirectory("caisse-selftest").toFile();
            Db db = new Db(dir);
            List<Db.Produit> produits = db.produits(true);
            System.out.println("SELFTEST dataDir=" + dir.getAbsolutePath());
            System.out.println("SELFTEST produits actifs=" + produits.size());
            for (Db.Produit p : produits)
                System.out.println("  [" + Db.CATEGORIES[p.categorie] + "] " + p.nom + " = " + p.prix + " DA (" + p.image + ")");
            int[] parCat = new int[Db.CATEGORIES.length];
            for (Db.Produit p : produits) parCat[p.categorie]++;
            System.out.println("SELFTEST categories=" + Arrays.toString(parCat)
                    + " (attendu [8, 2, 6, 5] sur base fraiche)");
            if (produits.size() == 21 && !Arrays.equals(parCat, new int[]{8, 2, 6, 5}))
                throw new IllegalStateException("repartition categories incorrecte");
            List<Db.Ligne> lignes = Arrays.asList(
                    new Db.Ligne("Sandwich shawarma", 350, 2),
                    new Db.Ligne("Tacos shawarma", 550, 1),
                    new Db.Ligne("Canettes", 100, 2));
            int id = db.enregistrerVente("Vendeur 1", lignes, 2000);
            List<Db.Vente> ventes = db.ventes(LocalDate.now(), LocalDate.now());
            System.out.println("SELFTEST vente enregistree id=" + id + " total attendu=1450 monnaie attendue=550");
            for (Db.Vente v : ventes)
                System.out.println("SELFTEST journal: ticket N°" + v.id + " " + v.dateHeure +
                        " total=" + v.total + " recu=" + v.recu + " monnaie=" + v.monnaie +
                        " lignes=" + v.lignes.size());
            int newId = db.ajouterProduit("Produit test", 123, 0, null, true);
            System.out.println("SELFTEST ajout produit id=" + newId +
                    " total produits=" + db.produits(true).size());
            db.setSetting("theme", "noir-or");
            System.out.println("SELFTEST reglage theme=" + db.getSetting("theme", "?"));
            db.definirPin("Admin", "1234");
            String[] u = db.verifierPin("1234");
            System.out.println("SELFTEST PIN ok=" + (u != null ? u[0] + "/" + u[1] : "ECHEC"));
            // ---- Phase 2 : stock, achats, recettes, alertes, rapports, sauvegarde ----
            java.util.List<Db.Ingredient> ings = db.ingredients();
            System.out.println("SELFTEST ingredients seeds=" + ings.size());
            if (ings.size() < 12) throw new IllegalStateException("ingredients seeds manquants");
            Db.Ingredient pain = null, poulet = null;
            for (Db.Ingredient i : ings) {
                if (i.nom.equals("Pain sandwich")) pain = i;
                if (i.nom.equals("Poulet shawarma")) poulet = i;
            }
            db.achat("Fournisseur Test", pain.id, 100, 1000, "Admin");      // 10 DA/piece
            db.achat("Fournisseur Test", poulet.id, 10, 8000, "Admin");     // 800 DA/kg
            pain = db.ingredient(pain.id); poulet = db.ingredient(poulet.id);
            System.out.println("SELFTEST achat pain qte=" + pain.quantite + " cout=" + pain.coutUnitaire
                    + " poulet qte=" + poulet.quantite + " cout=" + poulet.coutUnitaire);
            if (pain.quantite != 100 || pain.coutUnitaire != 10 || poulet.quantite != 10)
                throw new IllegalStateException("achat incorrect");
            db.modifierIngredient(pain.id, pain.nom, pain.unite, 5, pain.coutUnitaire); // seuil alerte 5
            int sandwichId = -1;
            for (Db.Produit pr : db.produits(true)) if (pr.nom.equals("Sandwich shawarma")) sandwichId = pr.id;
            java.util.Map<Integer, Double> recette = new java.util.LinkedHashMap<>();
            recette.put(pain.id, 1.0); recette.put(poulet.id, 0.1);
            db.definirRecette(sandwichId, recette);
            int id2 = db.enregistrerVente("Vendeur 1", Arrays.asList(
                    new Db.Ligne(sandwichId, "Sandwich shawarma", 350, 2),
                    new Db.Ligne("Canettes", 100, 1)), 1000);
            pain = db.ingredient(pain.id); poulet = db.ingredient(poulet.id);
            System.out.println("SELFTEST vente2 id=" + id2 + " deduction recette pain=" + pain.quantite
                    + " (attendu 98) poulet=" + poulet.quantite + " (attendu 9.8)");
            if (pain.quantite != 98 || Math.abs(poulet.quantite - 9.8) > 0.001)
                throw new IllegalStateException("deduction recette incorrecte");
            db.mouvementStock(pain.id, "sortie", 95, "Test alerte", "Admin");
            System.out.println("SELFTEST alertes stock=" + db.alertesStock().size()
                    + " (pain=" + db.ingredient(pain.id).quantite + " <= seuil 5)");
            if (db.alertesStock().isEmpty()) throw new IllegalStateException("alerte stock non detectee");
            Db.Rapport rap = db.rapport(LocalDate.now(), LocalDate.now());
            System.out.println("SELFTEST rapport CA=" + rap.ca + " (attendu 2250) tickets=" + rap.tickets
                    + " ticketMoyen=" + rap.ticketMoyen()
                    + " meilleure=" + (rap.meilleuresVentes.isEmpty() ? "-" :
                        rap.meilleuresVentes.get(0).nom + " x" + rap.meilleuresVentes.get(0).quantite
                        + " " + rap.meilleuresVentes.get(0).ca + " DA")
                    + " margeEstimee=" + rap.margeEstimee() + " couverture=" + rap.couverturePct() + "%");
            if (rap.ca != 2250 || rap.tickets != 2) throw new IllegalStateException("rapport incorrect");
            // Sauvegarde + rotation (7) + restauration
            File dossierBackup = new File(dir, "sauvegardes");
            db.setSetting("dossier_sauvegarde", dossierBackup.getAbsolutePath());
            File derniere = null;
            for (int i = 0; i < 8; i++) derniere = db.sauvegarderVers(dossierBackup);
            File[] copies = dossierBackup.listFiles((d2, n) -> n.startsWith("caisse-") && n.endsWith(".db"));
            System.out.println("SELFTEST sauvegardes conservees=" + (copies == null ? 0 : copies.length)
                    + " (attendu 7) derniere=" + derniere.getName());
            if (copies == null || copies.length != 7) throw new IllegalStateException("rotation sauvegarde incorrecte");
            int nbAvant = db.produits(true).size();
            db.ajouterProduit("Produit apres sauvegarde", 999, 0, null, true);
            File securite = db.restaurer(derniere);
            int nbApres = db.produits(true).size();
            System.out.println("SELFTEST restauration produits avant=" + nbAvant + " apres=" + nbApres
                    + " copieSecurite=" + securite.getName() + " existe=" + securite.isFile());
            if (nbApres != nbAvant || !securite.isFile())
                throw new IllegalStateException("restauration incorrecte");
            // ---- Remise, attente, fond, cloture Z (2026-12-19) ----
            int idRemise = db.enregistrerVente("Vendeur 1", Arrays.asList(
                    new Db.Ligne("Tacos shawarma", 550, 2)), 1000, 110, "10 %");
            Db.Vente vRemise = null;
            for (Db.Vente v : db.ventes(LocalDate.now(), LocalDate.now())) if (v.id == idRemise) vRemise = v;
            System.out.println("SELFTEST remise total=" + vRemise.total + " (attendu 990) remise=" + vRemise.remise
                    + " detail=" + vRemise.remiseDetail + " monnaie=" + vRemise.monnaie);
            if (vRemise.total != 990 || vRemise.remise != 110) throw new IllegalStateException("remise incorrecte");
            int attId = db.mettreEnAttente(Arrays.asList(
                    new Db.Ligne(sandwichId, "Sandwich shawarma", 350, 1),
                    new Db.Ligne("Canettes", 100, 2)), 50, "50 DA");
            java.util.List<Db.TicketAttente> att = db.ticketsAttente();
            System.out.println("SELFTEST attente id=" + attId + " nb=" + att.size()
                    + " total=" + att.get(0).total + " (attendu 500) lignes=" + att.get(0).lignes.size());
            if (att.size() != 1 || att.get(0).total != 500 || att.get(0).lignes.size() != 2)
                throw new IllegalStateException("ticket en attente incorrect");
            db.supprimerAttente(attId);
            if (!db.ticketsAttente().isEmpty()) throw new IllegalStateException("suppression attente incorrecte");
            db.setFondCaisse(2000);
            Db.Cloture recap = db.recapJour(LocalDate.now(), db.fondCaisse());
            System.out.println("SELFTEST recap tickets=" + recap.tickets + " CA=" + recap.ca
                    + " remises=" + recap.remises + " fond=" + recap.fond
                    + " especesAttendues=" + recap.especesAttendues + " (attendu fond+CA=" + (2000 + recap.ca) + ")");
            if (recap.especesAttendues != 2000 + recap.ca || recap.remises != 110)
                throw new IllegalStateException("recap cloture incorrect");
            Db.Cloture z = db.cloturerJournee(LocalDate.now(), 2000, "Admin");
            System.out.println("SELFTEST cloture Z date=" + z.date + " CA=" + z.ca
                    + " especes=" + z.especesAttendues + " historique=" + db.clotures().size());
            boolean refus = false;
            try { db.annulerVente(idRemise); } catch (IllegalStateException ex) { refus = true;
                System.out.println("SELFTEST annulation jour cloture refusee : " + ex.getMessage()); }
            if (!refus) throw new IllegalStateException("annulation apres cloture non refusee");
            System.out.println("SELFTEST OK");
            db.close();
            return;
        }
        launch(args);
    }

    @Override public void start(Stage stage) throws Exception {
        this.stage = stage;
        String dataEnv = System.getenv("CAISSE_DATA_DIR");
        db = (dataEnv != null && !dataEnv.isEmpty()) ? new Db(new File(dataEnv)) : new Db();
        db.sauvegardeAuto(false); // sauvegarde quotidienne si configuree, jamais bloquante
        root = new BorderPane();
        root.setTop(buildTopBar());
        root.setLeft(buildSidebar());
        int winW = 1600, winH = 950;
        String win = System.getenv("CAISSE_WINDOW");
        if (win != null && win.matches("\\d+x\\d+")) {
            String[] wh = win.split("x");
            winW = Integer.parseInt(wh[0]); winH = Integer.parseInt(wh[1]);
        }
        String catEnv = System.getenv("CAISSE_CATEGORY");
        if (catEnv != null && catEnv.matches("[1-4]")) currentCategory = Integer.parseInt(catEnv) - 1;
        scene = new Scene(root, winW, winH);
        applyTheme();
        stage.setTitle("Caisse Shawarma +213");
        Image icon = loadImage("logo-magasin.png");
        if (icon != null) stage.getIcons().add(icon);
        stage.setScene(scene);
        if (win == null) stage.setMaximized(true);
        installShortcuts();
        String screenEnv = System.getenv("CAISSE_SCREEN");
        if (db.getBool("pin_actif")) showPinScreen();
        else if (screenEnv != null && screenEnv.matches("vente|journal|produits|stock|rapport|reglages"))
            showScreen(screenEnv);
        else showScreen("vente");
        stage.show();
        // Capture d'ecran de test : CAISSE_SCREENSHOT=/chemin/image.png
        String shot = System.getenv("CAISSE_SCREENSHOT");
        if (shot != null && !shot.isEmpty()) {
            Timeline t = new Timeline(new KeyFrame(Duration.seconds(2), e -> {
                try {
                    javafx.scene.image.WritableImage img = scene.snapshot(null);
                    java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(
                            (int) img.getWidth(), (int) img.getHeight(),
                            java.awt.image.BufferedImage.TYPE_INT_ARGB);
                    javafx.scene.image.PixelReader pr = img.getPixelReader();
                    for (int y = 0; y < img.getHeight(); y++)
                        for (int x = 0; x < img.getWidth(); x++)
                            bi.setRGB(x, y, pr.getArgb(x, y));
                    javax.imageio.ImageIO.write(bi, "png", new File(shot));
                    System.out.println("SCREENSHOT " + shot);
                } catch (Exception ex) { ex.printStackTrace(); }
                Platform.exit();
            }));
            t.play();
        }
    }

    @Override public void stop() {
        if (db != null) { db.sauvegardeAuto(true); db.close(); } // sauvegarde a la fermeture
    }

    // ---------------- Barre du haut / horloge ----------------
    private HBox buildTopBar() {
        HBox bar = new HBox(16);
        bar.getStyleClass().add("topbar");
        bar.setAlignment(Pos.CENTER_LEFT);
        Image logo = loadImage("logo-magasin.png");
        if (logo != null) {
            ImageView iv = new ImageView(logo);
            iv.setFitHeight(42); iv.setPreserveRatio(true);
            bar.getChildren().add(iv);
        }
        Label title = new Label("SHAWARMA +213"); title.getStyleClass().add("title");
        Label sub = new Label("ORIGINAL TASTE"); sub.getStyleClass().add("subtitle");
        searchField = new TextField();
        searchField.setPromptText("Rechercher (Ctrl+F)…");
        searchField.getStyleClass().add("search");
        searchField.setPrefWidth(260);
        searchField.textProperty().addListener((o, a, b) -> { if ("vente".equals(currentScreen)) refreshGrid(); });
        Region spacer = new Region(); HBox.setHgrow(spacer, Priority.ALWAYS);
        userLabel = new Label(); userLabel.getStyleClass().add("user");
        clockLabel = new Label(); clockLabel.getStyleClass().add("clock");
        VBox right = new VBox(2, userLabel, clockLabel); right.setAlignment(Pos.CENTER_RIGHT);
        bar.getChildren().addAll(title, sub, searchField, spacer, right);
        updateUserLabel();
        Timeline tl = new Timeline(new KeyFrame(Duration.seconds(1), e -> updateClock()));
        tl.setCycleCount(Timeline.INDEFINITE); tl.play(); updateClock();
        return bar;
    }
    private void updateClock() {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Africa/Algiers"));
        clockLabel.setText(now.format(DateTimeFormatter.ofPattern("dd/MM/yyyy   HH:mm:ss")));
    }
    private void updateUserLabel() {
        if (userLabel != null)
            userLabel.setText(currentUser + (db.getBool("pin_actif") ? "" : "  •  PIN off"));
    }

    // ---------------- Barre laterale ----------------
    private VBox buildSidebar() {
        VBox side = new VBox();
        side.getStyleClass().add("sidebar");
        side.setPrefWidth(130);
        String[][] items = {{"vente", "Vente\nF1"}, {"journal", "Journal\nF2"}, {"produits", "Produits\nF3"},
                {"stock", "Stock\nF4"}, {"rapport", "Rapport\nF5"}, {"calcul", "Calcul.\nF9"}, {"reglages", "Réglages\nF12"}};
        for (String[] it : items) {
            Button b = new Button(it[1]);
            b.setWrapText(true); b.setAlignment(Pos.CENTER);
            b.getStyleClass().add("side-btn");
            b.setMaxWidth(Double.MAX_VALUE);
            b.setUserData(it[0]);
            b.setOnAction(e -> { if ("calcul".equals(it[0])) showCalculator(); else showScreen(it[0]); });
            sideButtons.add(b);
            side.getChildren().add(b);
        }
        return side;
    }
    private void updateStockBadge() {
        try {
            int n = db.alertesStock().size();
            for (Button b : sideButtons)
                if ("stock".equals(b.getUserData()))
                    b.setText(n > 0 ? "Stock (" + n + ")\nF4" : "Stock\nF4");
        } catch (Exception ignored) { }
    }
    private void markSidebar() {
        updateStockBadge();
        for (Button b : sideButtons) {
            b.getStyleClass().remove("active");
            if (currentScreen.equals(b.getUserData())) b.getStyleClass().add("active");
        }
    }

    private void showScreen(String name) {
        currentScreen = name; markSidebar();
        switch (name) {
            case "vente": root.setCenter(buildSaleScreen()); break;
            case "journal": root.setCenter(buildJournalScreen()); break;
            case "produits": root.setCenter(buildProductsScreen()); break;
            case "reglages": root.setCenter(buildSettingsScreen()); break;
            case "stock": root.setCenter(buildStockScreen()); break;
            case "rapport": root.setCenter(buildRapportsScreen()); break;
            default: root.setCenter(buildSaleScreen());
        }
    }
    private VBox stubScreen(String titre, String texte) {
        VBox box = new VBox(); box.getStyleClass().add("panel");
        box.setMargin(box, new Insets(20));
        Label h = new Label(titre); h.getStyleClass().add("h");
        Label t = new Label(texte); t.getStyleClass().add("label"); t.setWrapText(true);
        box.getChildren().addAll(h, t);
        VBox wrap = new VBox(box); wrap.setPadding(new Insets(20));
        return wrap;
    }

    // ---------------- Ecran de vente ----------------
    private BorderPane buildSaleScreen() {
        BorderPane pane = new BorderPane();
        HBox cats = new HBox(10);
        cats.setPadding(new Insets(10, 12, 6, 12));
        catButtons.clear();
        for (int i = 0; i < Db.CATEGORIES.length; i++) {
            final int idx = i;
            Button b = new Button(Db.CATEGORIES[i] + "\nCtrl+" + (i + 1));
            b.getStyleClass().add("cat-btn");
            b.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(b, Priority.ALWAYS);
            b.setOnAction(e -> { currentCategory = idx; selectedTile = 0; refreshGrid(); });
            catButtons.add(b); cats.getChildren().add(b);
        }
        pane.setTop(cats);
        grid = new GridPane();
        grid.setHgap(10); grid.setVgap(10);
        grid.setPadding(new Insets(8, 12, 12, 12));
        grid.setAlignment(Pos.TOP_CENTER);
        gridScroll = new ScrollPane(grid);
        gridScroll.setFitToWidth(true);
        gridScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        gridScroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        // Tuiles responsives : toute la categorie (max 8) tient sur un ecran, sans scroll.
        gridScroll.widthProperty().addListener((o, a, b) -> layoutTiles());
        gridScroll.heightProperty().addListener((o, a, b) -> layoutTiles());
        pane.setCenter(gridScroll);
        pane.setRight(buildTicketPanel());
        refreshGrid();
        refreshTicket();
        return pane;
    }

    private void refreshGrid() {
        if (grid == null) return;
        for (int i = 0; i < catButtons.size(); i++) {
            catButtons.get(i).getStyleClass().remove("active");
            if (i == currentCategory) catButtons.get(i).getStyleClass().add("active");
        }
        grid.getChildren().clear();
        tileNodes.clear(); tileImages.clear(); tileProducts.clear();
        String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        int col = 0, row = 0;
        try {
            for (Db.Produit p : db.produits(true)) {
                boolean match = q.isEmpty() ? p.categorie == currentCategory
                        : p.nom.toLowerCase(Locale.ROOT).contains(q);
                if (match) {
                    grid.add(buildTile(p), col, row);
                    if (++col == 4) { col = 0; row++; }
                }
            }
        } catch (Exception e) { error(e); }
        if (tileNodes.isEmpty()) {
            Label none = new Label("Aucun produit dans cette catégorie.");
            none.setStyle("-fx-text-fill: white; -fx-font-size: 16px;");
            grid.add(none, 0, 0);
        }
        if (selectedTile >= tileNodes.size()) selectedTile = 0;
        if (selectedTile < 0) selectedTile = 0;
        applyTileSelection();
        layoutTiles();
        Platform.runLater(this::layoutTiles);
    }

    private VBox buildTile(Db.Produit p) {
        VBox tile = new VBox(5);
        tile.getStyleClass().add("tile");
        Image img = p.image == null ? null : loadImage(p.image);
        ImageView iv = new ImageView(img);
        iv.setPreserveRatio(false);
        iv.setSmooth(true);
        tile.getChildren().add(iv);
        Label price = new Label(p.prix + " DA");
        price.getStyleClass().add("price-band");
        price.setMaxWidth(Double.MAX_VALUE);
        price.setPrefHeight(30); price.setMinHeight(30);
        Label name = new Label(p.nom);
        name.getStyleClass().add("name");
        name.setWrapText(true);
        name.setPrefHeight(44); name.setMinHeight(44);
        name.setAlignment(Pos.TOP_LEFT);
        tile.getChildren().addAll(price, name);
        final int idx = tileNodes.size();
        tile.setOnMouseClicked(e -> { selectedTile = idx; applyTileSelection(); addToTicket(p); });
        tileNodes.add(tile); tileImages.add(iv); tileProducts.add(p);
        return tile;
    }

    /** Surligne la tuile selectionnee au clavier (bordure epaisse, voir CSS .tile.selected). */
    private void applyTileSelection() {
        for (int i = 0; i < tileNodes.size(); i++) {
            tileNodes.get(i).getStyleClass().remove("selected");
            if (i == selectedTile) tileNodes.get(i).getStyleClass().add("selected");
        }
    }
    private void moveSelection(int delta) {
        if (tileNodes.isEmpty()) return;
        selectedTile = Math.max(0, Math.min(tileNodes.size() - 1, selectedTile + delta));
        applyTileSelection();
    }
    private void changeSelectedQty(int delta) {
        if (tileProducts.isEmpty() || selectedTile >= tileProducts.size()) return;
        Db.Produit p = tileProducts.get(selectedTile);
        if (delta > 0) { addToTicket(p); return; }
        Db.Ligne l = ticket.get(p.id);
        if (l == null) return;
        if (--l.quantite <= 0) { ticket.remove(p.id); ticketProducts.remove(p.id); }
        refreshTicket();
    }

    /**
     * Dimensionne les tuiles selon la place reelle : 4 colonnes x 2 lignes,
     * toute la categorie (max 8 produits) visible sans defilement, a 1280x800
     * comme a 1920x1080. Mode Tactile : grandes tuiles, defilement autorise.
     */
    private void layoutTiles() {
        if (grid == null || gridScroll == null || tileNodes.isEmpty()) return;
        double availW = gridScroll.getWidth();
        double availH = gridScroll.getHeight();
        if (availW < 200 || availH < 200) { // avant le premier layout : estimation
            availW = scene.getWidth() - 130 - 356;
            availH = scene.getHeight() - 150;
        }
        double tileW, tileH;
        if (db.getBool("mode_tactile")) {
            tileW = 320; tileH = 400;
        } else {
            // padding grille 12+12, 3 espaces de 10 entre 4 colonnes
            tileW = Math.min(220, Math.floor((availW - 24 - 30) / 4));
            // padding grille 8+12, 1 espace de 10 entre 2 lignes
            double maxH = Math.floor((availH - 20 - 10) / 2);
            tileH = Math.min(maxH, Math.floor(tileW * 1.30));
            tileW = Math.max(120, tileW); tileH = Math.max(170, tileH);
        }
        double imgW = tileW - 12;                    // padding tuile 6+6
        double imgH = Math.max(60, tileH - 12 - 10 - 30 - 44); // padding + espaces + prix + nom
        for (int i = 0; i < tileNodes.size(); i++) {
            VBox t = tileNodes.get(i);
            t.setPrefSize(tileW, tileH); t.setMinSize(tileW, tileH); t.setMaxSize(tileW, tileH);
            ImageView iv = tileImages.get(i);
            iv.setFitWidth(imgW); iv.setFitHeight(imgH);
            // Nom sur 2 lignes max, jamais tronque par des points de suspension
            Label name = (Label) t.getChildren().get(2);
            name.setPrefWidth(imgW); name.setMaxWidth(imgW);
        }
        grid.setPrefWidth(availW);
    }

    private Image loadImage(String name) {
        // 1) image ajoutee par l'admin (dossier de donnees) 2) ressource embarquee
        try {
            File f = new File(new File(db.dataDir, "images"), name);
            if (f.exists()) return new Image(f.toURI().toString(), 512, 512, true, true);
        } catch (Exception ignored) { }
        try (InputStream in = getClass().getResourceAsStream("/images/" + name)) {
            if (in != null) return new Image(in, 512, 512, true, true);
        } catch (Exception ignored) { }
        return null;
    }

    // ---------------- Ticket ----------------
    private VBox buildTicketPanel() {
        VBox panel = new VBox();
        panel.getStyleClass().add("ticket");
        panel.setPrefWidth(340);
        BorderPane.setMargin(panel, new Insets(10, 12, 12, 0));
        Label h = new Label("Ticket en cours"); h.getStyleClass().add("h");
        ticketBox = new VBox(10);
        ScrollPane scroll = new ScrollPane(ticketBox);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        totalLabel = new Label("TOTAL   0 DA"); totalLabel.getStyleClass().add("total");
        recuField = new TextField();
        recuField.setPromptText("Montant reçu (DA)");
        recuField.setStyle("-fx-font-size: 16px;");
        recuField.textProperty().addListener((o, a, b) -> updateMonnaie());
        monnaieLabel = new Label("Monnaie   0 DA"); monnaieLabel.getStyleClass().add("amount");
        remiseLabel = new Label(); remiseLabel.getStyleClass().add("line");
        Button remiseBtn = new Button("Remise % / DA");
        remiseBtn.getStyleClass().add("btn-ghost"); remiseBtn.setMaxWidth(Double.MAX_VALUE);
        remiseBtn.setOnAction(e -> showRemiseDialog());
        Button mettreAttente = new Button("Mettre en attente");
        mettreAttente.getStyleClass().add("btn-ghost"); mettreAttente.setMaxWidth(Double.MAX_VALUE);
        mettreAttente.setOnAction(e -> mettreTicketEnAttente());
        attenteBtn = new Button("Tickets en attente");
        attenteBtn.getStyleClass().add("btn-ghost"); attenteBtn.setMaxWidth(Double.MAX_VALUE);
        attenteBtn.setOnAction(e -> showAttenteDialog());
        Button valider = new Button("VALIDER (Entrée)");
        valider.getStyleClass().add("btn-primary"); valider.setMaxWidth(Double.MAX_VALUE);
        valider.setOnAction(e -> validateSale());
        Button annuler = new Button("Annuler (Échap)");
        annuler.getStyleClass().add("btn-ghost"); annuler.setMaxWidth(Double.MAX_VALUE);
        annuler.setOnAction(e -> cancelTicket(true));
        panel.getChildren().addAll(h, scroll, new Separator(), remiseLabel, totalLabel,
                new Label("Reçu :"), recuField, monnaieLabel, remiseBtn,
                new HBox(8, mettreAttente, attenteBtn), valider, annuler);
        HBox.setHgrow(mettreAttente, Priority.ALWAYS); HBox.setHgrow(attenteBtn, Priority.ALWAYS);
        if (db.getBool("impression_active")) {
            Button print = new Button("Imprimer le ticket");
            print.getStyleClass().add("btn-ghost"); print.setMaxWidth(Double.MAX_VALUE);
            print.setOnAction(e -> printTicket(null));
            panel.getChildren().add(print);
        }
        return panel;
    }

    private void addToTicket(Db.Produit p) {
        Db.Ligne l = ticket.get(p.id);
        if (l == null) { ticket.put(p.id, new Db.Ligne(p.id, p.nom, p.prix, 1)); ticketProducts.put(p.id, p); }
        else l.quantite++;
        refreshTicket();
    }
    private int ticketBrut() {
        int t = 0; for (Db.Ligne l : ticket.values()) t += l.sousTotal(); return t;
    }
    private int ticketTotal() { return Math.max(0, ticketBrut() - remiseMontant); }
    private void refreshTicket() {
        if (ticketBox == null) return;
        ticketBox.getChildren().clear();
        if (ticket.isEmpty()) {
            Label empty = new Label("Cliquez sur un produit pour l'ajouter.");
            empty.getStyleClass().add("line");
            ticketBox.getChildren().add(empty);
        }
        for (Map.Entry<Integer, Db.Ligne> e : ticket.entrySet()) {
            Db.Ligne l = e.getValue();
            Label name = new Label(l.quantite + " × " + l.produit);
            name.getStyleClass().add("line"); name.setWrapText(true);
            Label sub = new Label(l.sousTotal() + " DA");
            sub.getStyleClass().add("line");
            Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
            HBox row1 = new HBox(8, name, sp, sub);
            Button minus = new Button("−"); minus.getStyleClass().add("qty-btn");
            Button plus = new Button("+"); plus.getStyleClass().add("qty-btn");
            minus.setOnAction(ev -> {
                if (--l.quantite <= 0) { ticket.remove(e.getKey()); ticketProducts.remove(e.getKey()); }
                refreshTicket();
            });
            plus.setOnAction(ev -> { l.quantite++; refreshTicket(); });
            HBox row2 = new HBox(8, minus, plus);
            ticketBox.getChildren().add(new VBox(4, row1, row2));
        }
        if (remiseMontant > ticketBrut()) { remiseMontant = ticketBrut(); }
        if (remiseLabel != null) remiseLabel.setText(remiseMontant > 0
                ? "Sous-total " + ticketBrut() + " DA  •  Remise " +
                  (remiseDetail == null ? "" : "(" + remiseDetail + ") ") + "−" + remiseMontant + " DA"
                : "");
        totalLabel.setText("TOTAL   " + ticketTotal() + " DA");
        if (attenteBtn != null) {
            try { int n = db.ticketsAttente().size();
                  attenteBtn.setText("En attente (" + n + ")"); } catch (Exception ignored) { }
        }
        updateMonnaie();
    }
    private int parseRecu() {
        try { return Integer.parseInt(recuField.getText().trim().replace(" ", "")); }
        catch (Exception e) { return 0; }
    }
    private void updateMonnaie() {
        if (monnaieLabel == null) return;
        int m = parseRecu() - ticketTotal();
        monnaieLabel.setText("Monnaie   " + Math.max(0, m) + " DA");
    }
    private void cancelTicket(boolean confirm) {
        if (ticket.isEmpty()) return;
        if (confirm) {
            Alert a = new Alert(Alert.AlertType.CONFIRMATION,
                    "Annuler la commande en cours ?", ButtonType.YES, ButtonType.NO);
            a.setHeaderText(null);
            if (a.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        }
        ticket.clear(); ticketProducts.clear(); remiseMontant = 0; remiseDetail = null;
        if (recuField != null) recuField.clear();
        refreshTicket();
    }
    private void showRemiseDialog() {
        if (ticket.isEmpty()) { info("Le ticket est vide."); return; }
        TextField champ = new TextField(remiseMontant > 0 ? String.valueOf(remiseMontant) : "");
        champ.setPromptText("Ex. 10 pour 10 % ou 100 pour 100 DA");
        Button pct = new Button("Appliquer en %"), da = new Button("Appliquer en DA"),
               retirer = new Button("Retirer la remise");
        VBox box = new VBox(10, new Label("Remise sur le ticket (sous-total " + ticketBrut() + " DA) :"),
                champ, new HBox(8, pct, da), retirer);
        box.setPadding(new Insets(14));
        Stage d = new Stage(); d.setTitle("Remise"); d.initOwner(stage);
        Scene sc = new Scene(box, 380, 220); sc.getStylesheets().addAll(scene.getStylesheets());
        d.setScene(sc);
        pct.setOnAction(e -> {
            try { int v = Integer.parseInt(champ.getText().trim());
                  remiseMontant = Math.round(ticketBrut() * Math.max(0, Math.min(100, v)) / 100f);
                  remiseDetail = v + " %"; refreshTicket(); d.close();
            } catch (Exception ex) { info("Entrez un pourcentage (ex. 10)."); }
        });
        da.setOnAction(e -> {
            try { int v = Integer.parseInt(champ.getText().trim());
                  remiseMontant = Math.max(0, Math.min(ticketBrut(), v));
                  remiseDetail = v + " DA"; refreshTicket(); d.close();
            } catch (Exception ex) { info("Entrez un montant en DA (ex. 100)."); }
        });
        retirer.setOnAction(e -> { remiseMontant = 0; remiseDetail = null; refreshTicket(); d.close(); });
        d.show();
    }
    private void mettreTicketEnAttente() {
        if (ticket.isEmpty()) { info("Le ticket est vide."); return; }
        try {
            int id = db.mettreEnAttente(new ArrayList<>(ticket.values()), remiseMontant, remiseDetail);
            ticket.clear(); ticketProducts.clear(); remiseMontant = 0; remiseDetail = null;
            if (recuField != null) recuField.clear();
            refreshTicket();
            info("Ticket mis en attente (N°" + id + "). Rappelez-le avec le bouton « En attente ».");
        } catch (Exception e) { error(e); }
    }
    private void showAttenteDialog() {
        try {
            List<Db.TicketAttente> liste = db.ticketsAttente();
            VBox box = new VBox(10); box.setPadding(new Insets(14));
            if (liste.isEmpty()) box.getChildren().add(new Label("Aucun ticket en attente."));
            Stage d = new Stage(); d.setTitle("Tickets en attente"); d.initOwner(stage);
            for (Db.TicketAttente t : liste) {
                String heure = t.dateHeure.length() > 16 ? t.dateHeure.substring(11, 16) : t.dateHeure;
                Label l = new Label("N°" + t.id + "  •  " + heure + "  •  " + t.total + " DA" +
                        (t.remise > 0 ? "  (remise −" + t.remise + " DA)" : ""));
                l.setStyle("-fx-font-size: 16px; -fx-font-weight: bold;");
                Button rappeler = new Button("Rappeler"), supprimer = new Button("Supprimer");
                rappeler.setOnAction(e -> {
                    if (!ticket.isEmpty()) { info("Validez ou annulez d'abord le ticket en cours."); return; }
                    try {
                        ticket.clear(); ticketProducts.clear();
                        for (Db.Ligne lg : t.lignes) {
                            ticket.put(lg.produitId > 0 ? lg.produitId : -lg.hashCode(), lg);
                            for (Db.Produit pr : db.produits(false))
                                if (pr.id == lg.produitId) ticketProducts.put(pr.id, pr);
                        }
                        remiseMontant = t.remise; remiseDetail = t.remiseDetail;
                        db.supprimerAttente(t.id);
                        refreshTicket(); d.close();
                    } catch (Exception ex) { error(ex); }
                });
                supprimer.setOnAction(e -> {
                    try { db.supprimerAttente(t.id); d.close(); showAttenteDialog(); refreshTicket(); }
                    catch (Exception ex) { error(ex); }
                });
                box.getChildren().add(new VBox(4, l, new HBox(8, rappeler, supprimer)));
            }
            ScrollPane sp = new ScrollPane(box); sp.setFitToWidth(true);
            Scene sc = new Scene(sp, 420, 420); sc.getStylesheets().addAll(scene.getStylesheets());
            d.setScene(sc); d.show();
        } catch (Exception e) { error(e); }
    }
    private void validateSale() {
        if (ticket.isEmpty()) { info("Le ticket est vide."); return; }
        int total = ticketTotal();
        int recu = parseRecu();
        if (recu > 0 && recu < total) { info("Montant reçu insuffisant : " + recu + " DA < " + total + " DA."); return; }
        if (recu == 0) recu = total;
        try {
            List<Db.Ligne> lignes = new ArrayList<>(ticket.values());
            int id = db.enregistrerVente(currentUser, lignes, recu, remiseMontant, remiseDetail);
            ticket.clear(); ticketProducts.clear(); remiseMontant = 0; remiseDetail = null; recuField.clear(); refreshTicket();
            info("Vente enregistrée — ticket N°" + id + " • Total " + total +
                    " DA • Monnaie " + (recu - total) + " DA");
        } catch (Exception e) { error(e); }
    }
    private void printTicket(Db.Vente vente) {
        // Impression optionnelle (desactivee par defaut) : via le pilote Windows de la XP-470B.
        // Phase 1 : apercu texte ; l'impression reelle sera branchee avec le papier.
        info("Impression : rouleau " + db.getSetting("largeur_rouleau", "80") +
                " mm. Le branchement imprimante (Xprinter XP-470B) sera finalisé quand le papier sera là. " +
                "La vente reste enregistrée dans le journal.");
    }

    // ---------------- Journal / historique ----------------
    private BorderPane buildJournalScreen() {
        BorderPane pane = new BorderPane();
        pane.setPadding(new Insets(20));
        VBox top = new VBox(10);
        Label h = new Label("Journal / Historique des ventes");
        h.setStyle("-fx-text-fill: white; -fx-font-size: 24px; -fx-font-weight: bold;");
        DatePicker debut = new DatePicker(LocalDate.now());
        DatePicker fin = new DatePicker(LocalDate.now());
        Button jour = new Button("Aujourd'hui");
        Button semaine = new Button("7 jours");
        Button mois = new Button("30 jours");
        Label totaux = new Label();
        totaux.setStyle("-fx-text-fill: white; -fx-font-size: 17px; -fx-font-weight: bold;");
        TableView<Db.Vente> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<Db.Vente, String> cId = col("Ticket", v -> "N°" + v.id);
        TableColumn<Db.Vente, String> cDate = col("Date / heure", v -> v.dateHeure);
        TableColumn<Db.Vente, String> cVend = col("Vendeur", v -> v.vendeur);
        TableColumn<Db.Vente, String> cTotal = col("Total", v -> v.total + " DA");
        TableColumn<Db.Vente, String> cRecu = col("Reçu", v -> v.recu + " DA");
        TableColumn<Db.Vente, String> cMon = col("Monnaie", v -> v.monnaie + " DA");
        TableColumn<Db.Vente, String> cEtat = col("État", v -> v.annulee ? "Annulée" : "Valide");
        TableColumn<Db.Vente, String> cRemise = col("Remise",
                v -> v.remise > 0 ? "−" + v.remise + " DA" : "—");
        table.getColumns().addAll(cId, cDate, cVend, cTotal, cRemise, cRecu, cMon, cEtat);
        TextArea detail = new TextArea("Cliquez sur un ticket pour voir le détail.");
        detail.setEditable(false); detail.setPrefHeight(180);
        detail.setStyle("-fx-font-size: 16px;");
        Runnable reload = () -> {
            try {
                List<Db.Vente> ventes = db.ventes(debut.getValue(), fin.getValue());
                table.setItems(FXCollections.observableArrayList(ventes));
                int ca = 0, nb = 0;
                for (Db.Vente v : ventes) if (!v.annulee) { ca += v.total; nb++; }
                totaux.setText(nb + " vente(s) • Chiffre d'affaires : " + ca + " DA");
            } catch (Exception e) { error(e); }
        };
        jour.setOnAction(e -> { debut.setValue(LocalDate.now()); fin.setValue(LocalDate.now()); reload.run(); });
        semaine.setOnAction(e -> { debut.setValue(LocalDate.now().minusDays(6)); fin.setValue(LocalDate.now()); reload.run(); });
        mois.setOnAction(e -> { debut.setValue(LocalDate.now().minusDays(29)); fin.setValue(LocalDate.now()); reload.run(); });
        debut.setOnAction(e -> reload.run()); fin.setOnAction(e -> reload.run());
        table.getSelectionModel().selectedItemProperty().addListener((o, a, v) -> {
            if (v == null) return;
            StringBuilder sb = new StringBuilder();
            sb.append("SHAWARMA +213 — Ticket N°").append(v.id).append("\n")
              .append(v.dateHeure).append(" • ").append(v.vendeur)
              .append(v.annulee ? " • ANNULÉE" : "").append("\n\n");
            for (Db.Ligne l : v.lignes)
                sb.append(l.quantite).append(" × ").append(l.produit)
                  .append("   ").append(l.sousTotal()).append(" DA\n");
            if (v.remise > 0) sb.append("Remise ").append(v.remiseDetail == null ? "" : "(" + v.remiseDetail + ") ")
                    .append("−").append(v.remise).append(" DA\n");
            sb.append("\nTOTAL ").append(v.total).append(" DA • Reçu ").append(v.recu)
              .append(" DA • Monnaie ").append(v.monnaie).append(" DA");
            detail.setText(sb.toString());
        });
        Button annulerVente = new Button("Annuler la vente sélectionnée (admin)");
        annulerVente.setOnAction(e -> {
            Db.Vente v = table.getSelectionModel().getSelectedItem();
            if (v == null) { info("Sélectionnez d'abord un ticket."); return; }
            if (!isAdmin) { info("Annulation réservée à l'administrateur."); return; }
            Alert a = new Alert(Alert.AlertType.CONFIRMATION,
                    "Annuler le ticket N°" + v.id + " ? Il restera visible dans l'historique.",
                    ButtonType.YES, ButtonType.NO);
            a.setHeaderText(null);
            if (a.showAndWait().orElse(ButtonType.NO) == ButtonType.YES) {
                try { db.annulerVente(v.id); reload.run(); } catch (Exception ex) { error(ex); }
            }
        });
        Button reimprimer = new Button("Réimprimer");
        reimprimer.setOnAction(e -> printTicket(table.getSelectionModel().getSelectedItem()));
        HBox filtres = new HBox(10, new Label("Du"), debut, new Label("au"), fin, jour, semaine, mois);
        filtres.setAlignment(Pos.CENTER_LEFT);
        for (javafx.scene.Node n : filtres.getChildren())
            if (n instanceof Label) n.setStyle("-fx-text-fill: white; -fx-font-size: 15px;");
        top.getChildren().addAll(h, filtres, totaux);
        pane.setTop(top);
        BorderPane.setMargin(table, new Insets(14, 0, 14, 0));
        pane.setCenter(table);
        Button clotureBtn = new Button("Clôture de journée (Z)");
        clotureBtn.getStyleClass().add("btn-primary");
        clotureBtn.setOnAction(e -> showClotureDialog());
        Button histoBtn = new Button("Historique des clôtures");
        histoBtn.setOnAction(e -> showCloturesDialog());
        pane.setBottom(new VBox(10, detail, new HBox(10, annulerVente, reimprimer, clotureBtn, histoBtn)));
        reload.run();
        return pane;
    }
    private TableColumn<Db.Vente, String> col(String titre, java.util.function.Function<Db.Vente, String> f) {
        TableColumn<Db.Vente, String> c = new TableColumn<>(titre);
        c.setCellValueFactory(cd -> new SimpleStringProperty(f.apply(cd.getValue())));
        return c;
    }

    // ---------------- Produits (admin) ----------------
    private BorderPane buildProductsScreen() {
        BorderPane pane = new BorderPane();
        pane.setPadding(new Insets(20));
        Label h = new Label("Produits — ajouter / modifier (admin)");
        h.setStyle("-fx-text-fill: white; -fx-font-size: 24px; -fx-font-weight: bold;");
        TableView<Db.Produit> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<Db.Produit, String> cNom = new TableColumn<>("Nom");
        cNom.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().nom));
        TableColumn<Db.Produit, String> cPrix = new TableColumn<>("Prix");
        cPrix.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().prix + " DA"));
        TableColumn<Db.Produit, String> cCat = new TableColumn<>("Catégorie");
        cCat.setCellValueFactory(cd -> new SimpleStringProperty(Db.CATEGORIES[cd.getValue().categorie]));
        TableColumn<Db.Produit, String> cActif = new TableColumn<>("Actif");
        cActif.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().actif ? "Oui" : "Non"));
        table.getColumns().addAll(cNom, cPrix, cCat, cActif);
        Runnable reload = () -> {
            try { table.setItems(FXCollections.observableArrayList(db.produits(false))); }
            catch (Exception e) { error(e); }
        };
        // Formulaire
        TextField nom = new TextField(); nom.setPromptText("Nom du produit");
        TextField prix = new TextField(); prix.setPromptText("Prix (DA)");
        ComboBox<String> cat = new ComboBox<>(FXCollections.observableArrayList(Db.CATEGORIES));
        cat.getSelectionModel().select(0);
        CheckBox actif = new CheckBox("Produit actif (visible à la vente)");
        actif.setSelected(true);
        actif.setStyle("-fx-text-fill: white; -fx-font-size: 15px;");
        Label photoLabel = new Label("Photo : aucune (optionnel)");
        photoLabel.setStyle("-fx-text-fill: #d7e8df; -fx-font-size: 14px;");
        final String[] photoName = {null};
        final Integer[] editingId = {null};
        Button choisirPhoto = new Button("Choisir une photo…");
        choisirPhoto.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Images", "*.jpg", "*.jpeg", "*.png"));
            File f = fc.showOpenDialog(stage);
            if (f == null) return;
            try {
                File dir = new File(db.dataDir, "images"); dir.mkdirs();
                String name = System.currentTimeMillis() + "-" + f.getName().replaceAll("[^A-Za-z0-9._-]", "_");
                Files.copy(f.toPath(), new File(dir, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
                photoName[0] = name; photoLabel.setText("Photo : " + f.getName());
            } catch (Exception ex) { error(ex); }
        });
        Button nouveau = new Button("Nouveau produit");
        nouveau.setOnAction(e -> {
            editingId[0] = null; nom.clear(); prix.clear(); actif.setSelected(true);
            photoName[0] = null; photoLabel.setText("Photo : aucune (optionnel)");
            table.getSelectionModel().clearSelection();
        });
        Button enregistrer = new Button("Enregistrer le produit");
        enregistrer.getStyleClass().add("btn-primary");
        enregistrer.setOnAction(e -> {
            if (!isAdmin) { info("Réservé à l'administrateur."); return; }
            try {
                String n = nom.getText().trim();
                int p = Integer.parseInt(prix.getText().trim());
                if (n.isEmpty() || p < 0) { info("Nom et prix valides requis."); return; }
                int c = cat.getSelectionModel().getSelectedIndex();
                if (editingId[0] == null) db.ajouterProduit(n, p, c, photoName[0], actif.isSelected());
                else db.modifierProduit(editingId[0], n, p, c, photoName[0], actif.isSelected());
                info("Produit enregistré : " + n + " — " + p + " DA");
                nouveau.fire(); reload.run();
            } catch (NumberFormatException ex) { info("Le prix doit être un nombre entier (DA)."); }
              catch (Exception ex) { error(ex); }
        });
        table.getSelectionModel().selectedItemProperty().addListener((o, a, p) -> {
            if (p == null) return;
            editingId[0] = p.id; nom.setText(p.nom); prix.setText(String.valueOf(p.prix));
            cat.getSelectionModel().select(p.categorie); actif.setSelected(p.actif);
            photoName[0] = p.image;
            photoLabel.setText("Photo : " + (p.image == null ? "aucune" : p.image));
        });
        VBox form = new VBox(10);
        form.getStyleClass().add("panel"); form.setPrefWidth(420);
        Label fh = new Label("Ajouter / modifier un produit"); fh.getStyleClass().add("h");
        form.getChildren().addAll(fh, label("Nom du produit"), nom, label("Prix (DA)"), prix,
                label("Catégorie"), cat, choisirPhoto, photoLabel, actif, enregistrer, nouveau);
        pane.setTop(h);
        BorderPane.setMargin(table, new Insets(14, 16, 0, 0));
        BorderPane.setMargin(form, new Insets(14, 0, 0, 0));
        pane.setCenter(table); pane.setRight(form);
        reload.run();
        return pane;
    }
    private Label label(String s) { Label l = new Label(s); l.getStyleClass().add("label"); return l; }

    // ---------------- Stock / achats / recettes ----------------
    private static String fmt(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v)
                : String.format(Locale.ROOT, "%.2f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }
    private static double parseDouble(String s) {
        return Double.parseDouble(s.trim().replace(" ", "").replace(",", "."));
    }
    private <T> TableColumn<T, String> colS(String titre, java.util.function.Function<T, String> f) {
        TableColumn<T, String> c = new TableColumn<>(titre);
        c.setCellValueFactory(cd -> new SimpleStringProperty(f.apply(cd.getValue())));
        return c;
    }

    private BorderPane buildStockScreen() {
        BorderPane pane = new BorderPane();
        pane.setPadding(new Insets(16, 20, 16, 20));
        Label h = new Label("Stock — ingrédients, achats et recettes");
        h.setStyle("-fx-text-fill: white; -fx-font-size: 24px; -fx-font-weight: bold;");
        Label alertes = new Label();
        alertes.setStyle("-fx-text-fill: #ffb3b3; -fx-font-size: 16px; -fx-font-weight: bold;");
        alertes.setWrapText(true);
        pane.setTop(new VBox(6, h, alertes));

        // --- Onglet Ingrédients ---
        TableView<Db.Ingredient> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<Db.Ingredient, String> cIng = colS("Ingrédient", i -> i.nom);
        cIng.setPrefWidth(230);
        table.getColumns().addAll(
            cIng,
            colS("Unité", i -> i.unite),
            colS("Quantité", i -> fmt(i.quantite)),
            colS("Seuil alerte", i -> i.seuil > 0 ? fmt(i.seuil) : "—"),
            colS("Coût unit.", i -> i.coutUnitaire > 0 ? fmt(i.coutUnitaire) + " DA" : "—"),
            colS("Valeur stock", i -> fmt(i.valeur()) + " DA"),
            colS("État", i -> i.alerte() ? "⚠ STOCK BAS" : "OK"));
        table.setRowFactory(tv -> new TableRow<Db.Ingredient>() {
            @Override protected void updateItem(Db.Ingredient i, boolean empty) {
                super.updateItem(i, empty);
                setStyle(!empty && i != null && i.alerte()
                        ? "-fx-background-color: #f0b8b8;" : "");
            }
        });
        TextField ingNom = new TextField(); ingNom.setPromptText("Nom de l'ingrédient");
        ComboBox<String> ingUnite = new ComboBox<>(FXCollections.observableArrayList("kg", "pièce", "L", "g"));
        ingUnite.getSelectionModel().select(0);
        TextField ingSeuil = new TextField("0"); ingSeuil.setPromptText("Seuil d'alerte (0 = pas d'alerte)");
        TextField ingCout = new TextField("0"); ingCout.setPromptText("Coût unitaire (DA)");
        final Integer[] editingIng = {null};
        Button ingNouveau = new Button("Nouvel ingrédient");
        Button ingSave = new Button("Enregistrer l'ingrédient");
        ingSave.getStyleClass().add("btn-primary");

        // --- Onglet Mouvements & Achats ---
        ComboBox<String> mvtIng = new ComboBox<>();
        ComboBox<String> mvtType = new ComboBox<>(FXCollections.observableArrayList(
                "Entrée", "Sortie", "Ajustement (nouvelle quantité)"));
        mvtType.getSelectionModel().select(0);
        TextField mvtQte = new TextField(); mvtQte.setPromptText("Quantité");
        TextField mvtMotif = new TextField(); mvtMotif.setPromptText("Motif (obligatoire pour ajustement)");
        Button mvtBtn = new Button("Enregistrer le mouvement");
        mvtBtn.getStyleClass().add("btn-primary");
        TextField achFourn = new TextField(); achFourn.setPromptText("Fournisseur");
        ComboBox<String> achIng = new ComboBox<>();
        TextField achQte = new TextField(); achQte.setPromptText("Quantité reçue");
        TextField achCout = new TextField(); achCout.setPromptText("Coût total (DA)");
        Button achBtn = new Button("Enregistrer l'achat");
        achBtn.getStyleClass().add("btn-primary");
        TableView<Db.Mouvement> mvtTable = new TableView<>();
        mvtTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        mvtTable.getColumns().addAll(
            colS("Date", m -> m.dateHeure), colS("Ingrédient", m -> m.ingredient),
            colS("Type", m -> m.type), colS("Quantité", m -> fmt(m.quantite)),
            colS("Motif", m -> m.motif == null ? "" : m.motif),
            colS("Utilisateur", m -> m.utilisateur == null ? "" : m.utilisateur));

        // --- Onglet Recettes ---
        ComboBox<String> recProduit = new ComboBox<>();
        ComboBox<String> recIng = new ComboBox<>();
        TextField recQte = new TextField(); recQte.setPromptText("Quantité par produit vendu");
        ListView<String> recList = new ListView<>();
        final Map<Integer, Double> recetteEnCours = new LinkedHashMap<>();
        Button recAjout = new Button("Ajouter à la recette");
        Button recRetire = new Button("Retirer la ligne sélectionnée");
        Button recSave = new Button("Enregistrer la recette");
        recSave.getStyleClass().add("btn-primary");
        Label recNote = new Label("Recette optionnelle : à chaque vente, les ingrédients sont déduits du stock. "
                + "Un stock bas ou négatif ne bloque jamais une vente.");
        recNote.getStyleClass().add("label"); recNote.setWrapText(true);

        final Map<String, Integer> ingParNom = new HashMap<>();
        final Map<String, Integer> prodParNom = new HashMap<>();
        Runnable refreshRecList = () -> {
            recList.getItems().clear();
            try {
                for (Map.Entry<Integer, Double> e : recetteEnCours.entrySet()) {
                    Db.Ingredient i = db.ingredient(e.getKey());
                    if (i != null) recList.getItems().add(i.nom + " : " + fmt(e.getValue()) + " " + i.unite);
                }
            } catch (Exception e) { error(e); }
        };
        Runnable reload = () -> {
            try {
                List<Db.Ingredient> ings = db.ingredients();
                table.setItems(FXCollections.observableArrayList(ings));
                ingParNom.clear();
                List<String> noms = new ArrayList<>();
                for (Db.Ingredient i : ings) { ingParNom.put(i.nom, i.id); noms.add(i.nom); }
                for (ComboBox<String> cb : Arrays.asList(mvtIng, achIng, recIng)) {
                    String sel = cb.getValue();
                    cb.setItems(FXCollections.observableArrayList(noms));
                    if (sel != null && noms.contains(sel)) cb.setValue(sel);
                    else if (!noms.isEmpty()) cb.getSelectionModel().select(0);
                }
                mvtTable.setItems(FXCollections.observableArrayList(db.mouvements(60)));
                prodParNom.clear();
                List<String> prods = new ArrayList<>();
                for (Db.Produit pr : db.produits(false)) { prodParNom.put(pr.nom, pr.id); prods.add(pr.nom); }
                String selP = recProduit.getValue();
                recProduit.setItems(FXCollections.observableArrayList(prods));
                if (selP != null && prods.contains(selP)) recProduit.setValue(selP);
                else if (!prods.isEmpty()) recProduit.getSelectionModel().select(0);
                List<Db.Ingredient> al = db.alertesStock();
                if (al.isEmpty()) alertes.setText("Aucune alerte de stock bas.");
                else {
                    StringBuilder sb = new StringBuilder("⚠ Stock bas : ");
                    for (Db.Ingredient i : al)
                        sb.append(i.nom).append(" (").append(fmt(i.quantite)).append(" ")
                          .append(i.unite).append(" ≤ seuil ").append(fmt(i.seuil)).append(")   ");
                    alertes.setText(sb.toString());
                }
                updateStockBadge();
            } catch (Exception e) { error(e); }
        };

        ingNouveau.setOnAction(e -> {
            editingIng[0] = null; ingNom.clear(); ingSeuil.setText("0"); ingCout.setText("0");
            table.getSelectionModel().clearSelection();
        });
        ingSave.setOnAction(e -> {
            try {
                String n = ingNom.getText().trim();
                if (n.isEmpty()) { info("Nom de l'ingrédient requis."); return; }
                double seuil = parseDouble(ingSeuil.getText());
                double cout = parseDouble(ingCout.getText());
                if (editingIng[0] == null) {
                    int id = db.ajouterIngredient(n, ingUnite.getValue(), seuil);
                    if (cout > 0) db.modifierIngredient(id, n, ingUnite.getValue(), seuil, cout);
                } else db.modifierIngredient(editingIng[0], n, ingUnite.getValue(), seuil, cout);
                info("Ingrédient enregistré : " + n);
                ingNouveau.fire(); reload.run();
            } catch (NumberFormatException ex) { info("Seuil et coût doivent être des nombres."); }
              catch (Exception ex) { error(ex); }
        });
        table.getSelectionModel().selectedItemProperty().addListener((o, a, i) -> {
            if (i == null) return;
            editingIng[0] = i.id; ingNom.setText(i.nom);
            if (!ingUnite.getItems().contains(i.unite)) ingUnite.getItems().add(i.unite);
            ingUnite.setValue(i.unite); ingSeuil.setText(fmt(i.seuil)); ingCout.setText(fmt(i.coutUnitaire));
        });
        mvtBtn.setOnAction(e -> {
            try {
                Integer id = ingParNom.get(mvtIng.getValue());
                if (id == null) { info("Choisissez un ingrédient."); return; }
                String type = mvtType.getSelectionModel().getSelectedIndex() == 0 ? "entree"
                        : mvtType.getSelectionModel().getSelectedIndex() == 1 ? "sortie" : "ajustement";
                if (type.equals("ajustement") && mvtMotif.getText().trim().isEmpty()) {
                    info("Motif obligatoire pour un ajustement."); return;
                }
                db.mouvementStock(id, type, parseDouble(mvtQte.getText()),
                        mvtMotif.getText().trim(), currentUser);
                mvtQte.clear(); mvtMotif.clear(); reload.run();
                info("Mouvement enregistré.");
            } catch (NumberFormatException ex) { info("Quantité invalide."); }
              catch (Exception ex) { error(ex); }
        });
        achBtn.setOnAction(e -> {
            try {
                Integer id = ingParNom.get(achIng.getValue());
                if (id == null) { info("Choisissez un ingrédient."); return; }
                db.achat(achFourn.getText().trim(), id, parseDouble(achQte.getText()),
                        parseDouble(achCout.getText()), currentUser);
                achQte.clear(); achCout.clear(); reload.run();
                info("Achat enregistré : stock et coût unitaire mis à jour.");
            } catch (NumberFormatException ex) { info("Quantité et coût doivent être des nombres."); }
              catch (Exception ex) { error(ex); }
        });
        recProduit.setOnAction(e -> {
            try {
                recetteEnCours.clear();
                Integer pid = prodParNom.get(recProduit.getValue());
                if (pid != null) recetteEnCours.putAll(db.recette(pid));
                refreshRecList.run();
            } catch (Exception ex) { error(ex); }
        });
        recAjout.setOnAction(e -> {
            try {
                Integer id = ingParNom.get(recIng.getValue());
                if (id == null) { info("Choisissez un ingrédient."); return; }
                recetteEnCours.put(id, parseDouble(recQte.getText()));
                recQte.clear(); refreshRecList.run();
            } catch (NumberFormatException ex) { info("Quantité invalide (ex : 0,1 pour 100 g)."); }
        });
        recRetire.setOnAction(e -> {
            String sel = recList.getSelectionModel().getSelectedItem();
            if (sel == null) return;
            String nom = sel.substring(0, sel.lastIndexOf(" : "));
            Integer id = ingParNom.get(nom);
            if (id != null) recetteEnCours.remove(id);
            refreshRecList.run();
        });
        recSave.setOnAction(e -> {
            try {
                Integer pid = prodParNom.get(recProduit.getValue());
                if (pid == null) { info("Choisissez un produit."); return; }
                db.definirRecette(pid, recetteEnCours);
                info("Recette enregistrée pour " + recProduit.getValue() + ".");
            } catch (Exception ex) { error(ex); }
        });

        VBox ingForm = new VBox(10);
        ingForm.getStyleClass().add("panel"); ingForm.setPrefWidth(360);
        Label ifh = new Label("Ajouter / modifier"); ifh.getStyleClass().add("h");
        ingForm.getChildren().addAll(ifh, label("Nom"), ingNom, label("Unité"), ingUnite,
                label("Seuil d'alerte"), ingSeuil, label("Coût unitaire (DA)"), ingCout,
                ingSave, ingNouveau);
        HBox ingTab = new HBox(16, table, ingForm);
        HBox.setHgrow(table, Priority.ALWAYS);
        ingTab.setPadding(new Insets(12, 0, 0, 0));

        VBox mvtForm = new VBox(10);
        mvtForm.getStyleClass().add("panel"); mvtForm.setPrefWidth(380);
        Label mfh = new Label("Mouvement de stock"); mfh.getStyleClass().add("h");
        Label afh = new Label("Achat fournisseur"); afh.getStyleClass().add("h");
        mvtForm.getChildren().addAll(mfh, label("Ingrédient"), mvtIng, label("Type"), mvtType,
                label("Quantité"), mvtQte, label("Motif"), mvtMotif, mvtBtn,
                new Separator(), afh, label("Fournisseur"), achFourn, label("Ingrédient"), achIng,
                label("Quantité reçue"), achQte, label("Coût total (DA)"), achCout, achBtn);
        ScrollPane mvtScroll = new ScrollPane(mvtForm);
        mvtScroll.setFitToWidth(true);
        mvtScroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        HBox mvtTab = new HBox(16, mvtScroll, mvtTable);
        HBox.setHgrow(mvtTable, Priority.ALWAYS);
        mvtTab.setPadding(new Insets(12, 0, 0, 0));

        VBox recForm = new VBox(10);
        recForm.getStyleClass().add("panel"); recForm.setPrefWidth(420);
        Label rfh = new Label("Recette du produit"); rfh.getStyleClass().add("h");
        recList.setPrefHeight(220);
        recForm.getChildren().addAll(rfh, recNote, label("Produit"), recProduit,
                label("Ingrédient"), recIng, label("Quantité par produit"), recQte,
                recAjout, recList, recRetire, recSave);
        HBox recTab = new HBox(16, recForm);
        recTab.setPadding(new Insets(12, 0, 0, 0));

        TabPane tabs = new TabPane(
                new Tab("Ingrédients", ingTab),
                new Tab("Mouvements & Achats", mvtTab),
                new Tab("Recettes", recTab));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        BorderPane.setMargin(tabs, new Insets(12, 0, 0, 0));
        pane.setCenter(tabs);
        reload.run();
        recProduit.fireEvent(new javafx.event.ActionEvent());
        return pane;
    }

    // ---------------- Rapports ----------------
    private VBox barSection(String titre, List<Db.Agregat> data, boolean avecQuantite) {
        VBox box = new VBox(6);
        Label h = new Label(titre);
        h.setStyle("-fx-text-fill: white; -fx-font-size: 19px; -fx-font-weight: bold;");
        box.getChildren().add(h);
        long max = 0;
        for (Db.Agregat a : data) max = Math.max(max, a.ca);
        if (data.isEmpty() || max == 0) {
            Label none = new Label("Aucune vente sur la période.");
            none.getStyleClass().add("label"); box.getChildren().add(none);
            return box;
        }
        for (Db.Agregat a : data) {
            Label nom = new Label(a.nom);
            nom.setStyle("-fx-text-fill: white; -fx-font-size: 15px;");
            nom.setPrefWidth(300); nom.setMinWidth(300);
            Region barre = new Region();
            barre.getStyleClass().add("bar");
            barre.setPrefHeight(20); barre.setMinHeight(20);
            barre.setPrefWidth(Math.max(4, 380.0 * a.ca / max));
            Label val = new Label((avecQuantite ? a.quantite + " ×  •  " : "") + a.ca + " DA");
            val.setStyle("-fx-text-fill: #d7e8df; -fx-font-size: 15px; -fx-font-weight: bold;");
            HBox row = new HBox(10, nom, barre, val);
            row.setAlignment(Pos.CENTER_LEFT);
            box.getChildren().add(row);
        }
        return box;
    }

    private BorderPane buildRapportsScreen() {
        BorderPane pane = new BorderPane();
        pane.setPadding(new Insets(16, 20, 16, 20));
        Label h = new Label("Rapports");
        h.setStyle("-fx-text-fill: white; -fx-font-size: 24px; -fx-font-weight: bold;");
        DatePicker debut = new DatePicker(LocalDate.now());
        DatePicker fin = new DatePicker(LocalDate.now());
        Button jour = new Button("Jour"), semaine = new Button("Semaine"), mois = new Button("Mois");
        Button appliquer = new Button("Appliquer");
        Label kpis = new Label();
        kpis.setStyle("-fx-text-fill: white; -fx-font-size: 19px; -fx-font-weight: bold;");
        kpis.setWrapText(true);
        Label marge = new Label();
        marge.setStyle("-fx-text-fill: #d7e8df; -fx-font-size: 16px;");
        marge.setWrapText(true);
        Label comparaison = new Label();
        comparaison.setStyle("-fx-text-fill: #d7e8df; -fx-font-size: 16px;");
        comparaison.setWrapText(true);
        VBox contenu = new VBox(22);
        contenu.setPadding(new Insets(14, 4, 14, 4));
        Runnable reload = () -> {
            try {
                Db.Rapport r = db.rapport(debut.getValue(), fin.getValue());
                kpis.setText("Chiffre d'affaires : " + r.ca + " DA    •    Tickets : " + r.tickets
                        + "    •    Ticket moyen : " + fmt(r.ticketMoyen()) + " DA"
                        + "    •    Remises : −" + r.remises + " DA");
                marge.setText("Marge brute estimée : " + fmt(r.margeEstimee()) + " DA"
                        + "  (coût ingrédients estimé " + fmt(r.coutEstime) + " DA sur "
                        + fmt(r.caCouvert) + " DA de ventes couvertes par une recette — couverture "
                        + fmt(r.couverturePct()) + " % du CA ; le reste n'a pas de recette/coût connu)");
                LocalDate auj = LocalDate.now();
                long caAuj = db.caPeriode(auj, auj), caHier = db.caPeriode(auj.minusDays(1), auj.minusDays(1));
                long caSem = db.caPeriode(auj.minusDays(6), auj);
                long caSemPrec = db.caPeriode(auj.minusDays(13), auj.minusDays(7));
                comparaison.setText("Comparaison — Aujourd'hui : " + caAuj + " DA  •  Hier : " + caHier
                        + " DA  •  7 derniers jours : " + caSem + " DA  •  7 jours précédents : " + caSemPrec + " DA");
                List<Db.Agregat> top = r.meilleuresVentes.size() > 8
                        ? r.meilleuresVentes.subList(0, 8) : r.meilleuresVentes;
                contenu.getChildren().setAll(
                        barSection("Meilleures ventes", top, true),
                        barSection("Ventes par catégorie", r.parCategorie, true),
                        barSection("Ventes par vendeur", r.parVendeur, false));
            } catch (Exception e) { error(e); }
        };
        jour.setOnAction(e -> { debut.setValue(LocalDate.now()); fin.setValue(LocalDate.now()); reload.run(); });
        semaine.setOnAction(e -> { debut.setValue(LocalDate.now().minusDays(6)); fin.setValue(LocalDate.now()); reload.run(); });
        mois.setOnAction(e -> { debut.setValue(LocalDate.now().minusDays(29)); fin.setValue(LocalDate.now()); reload.run(); });
        appliquer.setOnAction(e -> reload.run());
        HBox filtres = new HBox(10, new Label("Du"), debut, new Label("au"), fin,
                appliquer, jour, semaine, mois);
        filtres.setAlignment(Pos.CENTER_LEFT);
        for (javafx.scene.Node n : filtres.getChildren())
            if (n instanceof Label) n.setStyle("-fx-text-fill: white; -fx-font-size: 15px;");
        Button clotureBtn = new Button("Clôture de journée (Z)");
        clotureBtn.getStyleClass().add("btn-primary");
        clotureBtn.setOnAction(e -> showClotureDialog());
        Button histoBtn = new Button("Historique des clôtures");
        histoBtn.setOnAction(e -> showCloturesDialog());
        pane.setTop(new VBox(10, h, filtres, kpis, marge, comparaison, new HBox(10, clotureBtn, histoBtn)));
        ScrollPane scroll = new ScrollPane(contenu);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        BorderPane.setMargin(scroll, new Insets(10, 0, 0, 0));
        pane.setCenter(scroll);
        reload.run();
        return pane;
    }

    // ---------------- Reglages ----------------
    private VBox buildSettingsScreen() {
        VBox box = new VBox(14);
        box.getStyleClass().add("panel");
        Label h = new Label("Réglages"); h.getStyleClass().add("h");
        ComboBox<String> theme = new ComboBox<>(FXCollections.observableArrayList(
                "Vert foncé / Orange feu (défaut)", "Noir & Or"));
        theme.getSelectionModel().select("noir-or".equals(db.getSetting("theme", "vert-orange")) ? 1 : 0);
        theme.setOnAction(e -> {
            try {
                db.setSetting("theme", theme.getSelectionModel().getSelectedIndex() == 1 ? "noir-or" : "vert-orange");
                applyTheme();
            } catch (Exception ex) { error(ex); }
        });
        CheckBox pin = new CheckBox("Code PIN activé (sinon la caisse s'ouvre directement)");
        pin.setSelected(db.getBool("pin_actif")); pin.setStyle("-fx-text-fill: white; -fx-font-size: 15px;");
        pin.setOnAction(e -> saveBool("pin_actif", pin.isSelected()));
        CheckBox tactile = new CheckBox("Mode Tactile (grandes tuiles) — désactivé par défaut");
        tactile.setSelected(db.getBool("mode_tactile")); tactile.setStyle("-fx-text-fill: white; -fx-font-size: 15px;");
        tactile.setOnAction(e -> saveBool("mode_tactile", tactile.isSelected()));
        CheckBox impression = new CheckBox("Impression ticket activée (Xprinter XP-470B) — désactivée tant qu'il n'y a pas de papier");
        impression.setSelected(db.getBool("impression_active")); impression.setStyle("-fx-text-fill: white; -fx-font-size: 15px;");
        impression.setOnAction(e -> saveBool("impression_active", impression.isSelected()));
        ComboBox<String> rouleau = new ComboBox<>(FXCollections.observableArrayList("58", "80", "100"));
        rouleau.getSelectionModel().select(db.getSetting("largeur_rouleau", "80"));
        rouleau.setOnAction(e -> {
            try { db.setSetting("largeur_rouleau", rouleau.getValue()); } catch (Exception ex) { error(ex); }
        });
        TextField fondField = new TextField(String.valueOf(db.fondCaisse()));
        fondField.setPromptText("Fond de caisse du matin (DA)");
        fondField.setMaxWidth(260);
        Button setFond = new Button("Enregistrer le fond de caisse");
        setFond.setOnAction(e -> {
            try { db.setFondCaisse(Integer.parseInt(fondField.getText().trim()));
                  info("Fond de caisse enregistré : " + db.fondCaisse() + " DA.");
            } catch (Exception ex) { info("Entrez le fond en DA (ex. 2000)."); }
        });
        Button testPrint = new Button("Imprimer un ticket test");
        testPrint.setOnAction(e -> printTicket(null));
        // PIN admin
        PasswordField pinField = new PasswordField(); pinField.setPromptText("Nouveau PIN admin (4 chiffres)");
        Button setPin = new Button("Définir le PIN admin");
        setPin.setOnAction(e -> {
            try {
                if (pinField.getText().length() < 4) { info("PIN : 4 chiffres minimum."); return; }
                db.definirPin("Admin", pinField.getText()); pinField.clear();
                info("PIN admin enregistré (haché, jamais en clair).");
            } catch (Exception ex) { error(ex); }
        });
        Label data = new Label("Données : " + db.dataDir.getAbsolutePath() +
                "\n(Conservées même après désinstallation.)");
        data.getStyleClass().add("label"); data.setWrapText(true);
        // ---- Sauvegarde ----
        Label bh = new Label("Sauvegarde"); bh.getStyleClass().add("h");
        Label dossierLabel = new Label();
        dossierLabel.getStyleClass().add("label"); dossierLabel.setWrapText(true);
        Label statutLabel = new Label();
        statutLabel.getStyleClass().add("label"); statutLabel.setWrapText(true);
        Runnable majBackupLabels = () -> {
            String dossier = db.getSetting("dossier_sauvegarde", "");
            boolean ok = dossier != null && !dossier.isEmpty() && new File(dossier).isDirectory();
            dossierLabel.setText("Dossier de sauvegarde (2e disque / clé USB) : "
                    + (dossier == null || dossier.isEmpty() ? "non configuré" : dossier)
                    + (dossier != null && !dossier.isEmpty() && !ok
                        ? "\n⚠ Dossier introuvable : branchez le disque/la clé. La caisse continue de fonctionner." : ""));
            statutLabel.setText("Dernière sauvegarde : " + db.getSetting("derniere_sauvegarde", "jamais")
                    + "\nStatut : " + db.getSetting("sauvegarde_statut", "—"));
        };
        CheckBox autoBackup = new CheckBox("Sauvegarde automatique (1×/jour + à la fermeture, 7 copies conservées)");
        autoBackup.setSelected(!"0".equals(db.getSetting("sauvegarde_auto", "1")));
        autoBackup.setStyle("-fx-text-fill: white; -fx-font-size: 15px;");
        autoBackup.setOnAction(e -> saveBool("sauvegarde_auto", autoBackup.isSelected()));
        Button choisirDossier = new Button("Choisir le dossier de sauvegarde…");
        choisirDossier.setOnAction(e -> {
            DirectoryChooser dc = new DirectoryChooser();
            dc.setTitle("Dossier de sauvegarde (2e disque / clé USB)");
            File f = dc.showDialog(stage);
            if (f == null) return;
            try { db.setSetting("dossier_sauvegarde", f.getAbsolutePath()); majBackupLabels.run(); }
            catch (Exception ex) { error(ex); }
        });
        Button sauvegarder = new Button("Sauvegarder maintenant");
        sauvegarder.getStyleClass().add("btn-primary");
        sauvegarder.setOnAction(e -> {
            try {
                String dossier = db.getSetting("dossier_sauvegarde", "");
                if (dossier == null || dossier.isEmpty()) {
                    info("Choisissez d'abord le dossier de sauvegarde (2e disque / clé USB)."); return;
                }
                File f = db.sauvegarderVers(new File(dossier));
                majBackupLabels.run();
                info("Sauvegarde créée : " + f.getAbsolutePath());
            } catch (Exception ex) {
                majBackupLabels.run();
                info("Sauvegarde impossible : " + ex.getMessage()
                        + "\nLa caisse continue de fonctionner normalement.");
            }
        });
        Button restaurer = new Button("Restaurer une sauvegarde…");
        restaurer.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            fc.setTitle("Choisir le fichier de sauvegarde");
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Sauvegardes caisse", "*.db"));
            String dossier = db.getSetting("dossier_sauvegarde", "");
            if (dossier != null && new File(dossier).isDirectory()) fc.setInitialDirectory(new File(dossier));
            File f = fc.showOpenDialog(stage);
            if (f == null) return;
            Alert a = new Alert(Alert.AlertType.CONFIRMATION,
                    "Restaurer " + f.getName() + " ? Les données actuelles seront remplacées "
                    + "(une copie de sécurité de la base actuelle sera conservée).",
                    ButtonType.YES, ButtonType.NO);
            a.setHeaderText(null);
            if (a.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
            try {
                File securite = db.restaurer(f);
                applyTheme(); updateUserLabel(); updateStockBadge(); majBackupLabels.run();
                info("Restauration terminée. Copie de sécurité de l'ancienne base : " + securite.getName());
            } catch (Exception ex) { error(ex); }
        });
        majBackupLabels.run();
        box.getChildren().addAll(h, label("Thème"), theme, pin, tactile, impression,
                label("Largeur du rouleau papier (mm)"), rouleau, testPrint,
                new Separator(), label("Fond de caisse du matin (DA)"), fondField, setFond,
                new Separator(), label("Code PIN administrateur"), pinField, setPin,
                new Separator(), bh, dossierLabel, choisirDossier, autoBackup,
                new HBox(10, sauvegarder, restaurer), statutLabel,
                new Separator(), data);
        VBox wrap = new VBox(box); wrap.setPadding(new Insets(20));
        ScrollPane scroll = new ScrollPane(wrap); scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox outer = new VBox(scroll); VBox.setVgrow(scroll, Priority.ALWAYS);
        return outer;
    }
    private void saveBool(String cle, boolean v) {
        try { db.setSetting(cle, v ? "1" : "0"); updateUserLabel(); }
        catch (Exception e) { error(e); }
    }
    private void applyTheme() {
        String css = "noir-or".equals(db.getSetting("theme", "vert-orange"))
                ? "/theme-noir-or.css" : "/theme-vert-orange.css";
        scene.getStylesheets().clear();
        scene.getStylesheets().add(getClass().getResource(css).toExternalForm());
    }

    // ---------------- Cloture de journee (Z) ----------------
    private String texteZ(Db.Cloture c) {
        return "SHAWARMA +213 — CLÔTURE DE JOURNÉE (Z)\n"
            + "Date : " + c.date + (c.dateHeure == null ? "" : "  •  clôturée le " + c.dateHeure) + "\n"
            + "Tickets valides : " + c.tickets + "\n"
            + "Chiffre d'affaires (net) : " + c.ca + " DA\n"
            + "Remises accordées : −" + c.remises + " DA (déjà déduites du CA)\n"
            + "Annulations : " + c.annulations + "\n"
            + "Fond de caisse du matin : " + c.fond + " DA\n"
            + "ESPÈCES ATTENDUES DANS LE TIROIR : " + c.especesAttendues + " DA";
    }
    private void printZ(Db.Cloture c) {
        if (db.getBool("impression_active"))
            info(texteZ(c) + "\n\n(Impression XP-470B : branchement finalisé avec le papier, "
                    + "rouleau " + db.getSetting("largeur_rouleau", "80") + " mm.)");
        else info(texteZ(c) + "\n\nImpression désactivée : activez-la dans Réglages (F12) pour réimprimer le Z.");
    }
    private void showClotureDialog() {
        try {
            if (db.estCloture(LocalDate.now())) {
                info("La journée d'aujourd'hui est déjà clôturée. Consultez l'historique des clôtures.");
                return;
            }
            TextField fond = new TextField(String.valueOf(db.fondCaisse()));
            fond.setPromptText("Fond de caisse du matin (DA)");
            Label recap = new Label(); recap.setStyle("-fx-font-size: 16px;");
            Runnable maj = () -> {
                try { int f = Integer.parseInt(fond.getText().trim());
                      recap.setText(texteZ(db.recapJour(LocalDate.now(), f)));
                } catch (Exception ex) { recap.setText("Entrez le fond de caisse en DA."); }
            };
            fond.textProperty().addListener((o, a, b) -> maj.run()); maj.run();
            Button confirmer = new Button("Clôturer la journée (Z)");
            confirmer.getStyleClass().add("btn-primary");
            VBox box = new VBox(12, new Label("Fond de caisse du matin (DA) :"), fond, recap, confirmer,
                    new Label("Après clôture, les ventes du jour ne pourront plus être annulées ni modifiées."));
            box.setPadding(new Insets(16));
            Stage d = new Stage(); d.setTitle("Clôture de journée (Z)"); d.initOwner(stage);
            Scene sc = new Scene(box, 520, 460); sc.getStylesheets().addAll(scene.getStylesheets());
            d.setScene(sc);
            confirmer.setOnAction(e -> {
                try {
                    int f = Integer.parseInt(fond.getText().trim());
                    db.setFondCaisse(f);
                    Db.Cloture c = db.cloturerJournee(LocalDate.now(), f, currentUser);
                    d.close(); printZ(c);
                } catch (Exception ex) { error(ex); }
            });
            d.show();
        } catch (Exception e) { error(e); }
    }
    private void showCloturesDialog() {
        try {
            List<Db.Cloture> liste = db.clotures();
            VBox box = new VBox(10); box.setPadding(new Insets(14));
            if (liste.isEmpty()) box.getChildren().add(new Label("Aucune clôture enregistrée."));
            for (Db.Cloture c : liste) {
                Label l = new Label(c.date + "  •  " + c.tickets + " tickets  •  CA " + c.ca
                        + " DA  •  espèces attendues " + c.especesAttendues + " DA");
                l.setStyle("-fx-font-size: 15px; -fx-font-weight: bold;");
                Button reimp = new Button("Réimprimer le Z");
                reimp.setOnAction(e -> printZ(c));
                box.getChildren().add(new VBox(4, l, reimp));
            }
            Stage d = new Stage(); d.setTitle("Historique des clôtures"); d.initOwner(stage);
            ScrollPane sp = new ScrollPane(box); sp.setFitToWidth(true);
            Scene sc = new Scene(sp, 560, 440); sc.getStylesheets().addAll(scene.getStylesheets());
            d.setScene(sc); d.show();
        } catch (Exception e) { error(e); }
    }

    // ---------------- Calculatrice ----------------
    private void showCalculator() {
        if (calcStage != null && calcStage.isShowing()) { calcStage.close(); return; }
        Stage calc = new Stage(); calcStage = calc;
        calc.setTitle("Calculatrice");
        TextField display = new TextField("0");
        display.setEditable(false); display.getStyleClass().add("calc-display");
        final double[] acc = {0}; final String[] op = {null}; final boolean[] fresh = {true};
        GridPane gp = new GridPane(); gp.setHgap(8); gp.setVgap(8); gp.setPadding(new Insets(12));
        String[][] keys = {{"7","8","9","÷"},{"4","5","6","×"},{"1","2","3","−"},{"0","C","=","+"}};
        for (int r = 0; r < 4; r++) for (int c = 0; c < 4; c++) {
            String k = keys[r][c];
            Button b = new Button(k);
            b.getStyleClass().add("calc-btn");
            if ("÷×−+=".contains(k)) b.getStyleClass().add("op");
            b.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
            GridPane.setHgrow(b, Priority.ALWAYS); GridPane.setVgrow(b, Priority.ALWAYS);
            b.setOnAction(e -> {
                try {
                    if (k.matches("[0-9]")) {
                        display.setText(fresh[0] ? k : display.getText() + k); fresh[0] = false;
                    } else if (k.equals("C")) { acc[0] = 0; op[0] = null; display.setText("0"); fresh[0] = true; }
                    else {
                        double cur = Double.parseDouble(display.getText());
                        if (op[0] != null && !fresh[0]) {
                            switch (op[0]) {
                                case "+": acc[0] += cur; break;
                                case "−": acc[0] -= cur; break;
                                case "×": acc[0] *= cur; break;
                                case "÷": acc[0] = cur == 0 ? 0 : acc[0] / cur; break;
                            }
                        } else acc[0] = cur;
                        op[0] = k.equals("=") ? null : k;
                        display.setText(acc[0] == Math.floor(acc[0])
                                ? String.valueOf((long) acc[0]) : String.valueOf(acc[0]));
                        fresh[0] = true;
                    }
                } catch (Exception ignored) { }
            });
            gp.add(b, c, r);
        }
        VBox box = new VBox(10, display, gp); box.setPadding(new Insets(12));
        Scene s = new Scene(box, 340, 420);
        s.getStylesheets().addAll(scene.getStylesheets());
        calc.setScene(s); calc.initOwner(stage); calc.show();
    }

    // ---------------- Ecran PIN ----------------
    private void showPinScreen() {
        VBox box = new VBox(16);
        box.setAlignment(Pos.CENTER); box.setPadding(new Insets(40));
        Image logo = loadImage("logo-magasin.png");
        if (logo != null) {
            ImageView iv = new ImageView(logo); iv.setFitHeight(220); iv.setPreserveRatio(true);
            box.getChildren().add(iv);
        }
        Label h = new Label("SHAWARMA +213 — Entrez votre code PIN");
        h.setStyle("-fx-text-fill: white; -fx-font-size: 24px; -fx-font-weight: bold;");
        PasswordField pin = new PasswordField();
        pin.setPromptText("Code PIN"); pin.setMaxWidth(260);
        pin.setStyle("-fx-font-size: 22px; -fx-alignment: center;");
        Button ok = new Button("Entrer"); ok.getStyleClass().add("btn-primary");
        Runnable tryPin = () -> {
            try {
                if (db.aucunPinDefini()) {
                    info("Aucun PIN défini : définissez le PIN admin dans Réglages. Entrée libre pour l'instant.");
                    isAdmin = true; showScreen("vente"); return;
                }
                String[] u = db.verifierPin(pin.getText());
                if (u == null) { info("Code PIN incorrect."); pin.clear(); return; }
                currentUser = u[0]; isAdmin = "admin".equals(u[1]);
                updateUserLabel(); showScreen("vente");
            } catch (Exception e) { error(e); }
        };
        ok.setOnAction(e -> tryPin.run());
        pin.setOnAction(e -> tryPin.run());
        box.getChildren().addAll(h, pin, ok);
        root.setCenter(box);
        Platform.runLater(pin::requestFocus);
    }

    // ---------------- Raccourcis clavier ----------------
    private void installShortcuts() {
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.DIGIT1, KeyCombination.CONTROL_DOWN),
                () -> { showScreen("vente"); currentCategory = 0; selectedTile = 0; refreshGrid(); });
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.DIGIT2, KeyCombination.CONTROL_DOWN),
                () -> { showScreen("vente"); currentCategory = 1; selectedTile = 0; refreshGrid(); });
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.DIGIT3, KeyCombination.CONTROL_DOWN),
                () -> { showScreen("vente"); currentCategory = 2; selectedTile = 0; refreshGrid(); });
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.DIGIT4, KeyCombination.CONTROL_DOWN),
                () -> { showScreen("vente"); currentCategory = 3; selectedTile = 0; refreshGrid(); });
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.F, KeyCombination.CONTROL_DOWN),
                () -> { showScreen("vente"); searchField.requestFocus(); searchField.selectAll(); });
        scene.setOnKeyPressed(e -> {
            // Touches de fonction : navigation sans souris, partout.
            switch (e.getCode()) {
                case F1: showScreen("vente"); e.consume(); return;
                case F2: showScreen("journal"); e.consume(); return;
                case F3: showScreen("produits"); e.consume(); return;
                case F4: showScreen("stock"); e.consume(); return;
                case F5: showScreen("rapport"); e.consume(); return;
                case F9: showCalculator(); e.consume(); return;
                case F12: showScreen("reglages"); e.consume(); return;
                default: break;
            }
            if (!"vente".equals(currentScreen)) return;
            if (e.getCode() == KeyCode.ESCAPE) { cancelTicket(true); return; }
            // Dans un champ de saisie, les touches gardent leur comportement normal.
            Object focus = scene.getFocusOwner();
            if (focus instanceof TextInputControl || focus instanceof ComboBox
                    || focus instanceof DatePicker) {
                if (e.getCode() == KeyCode.ENTER && focus == recuField) validateSale();
                return;
            }
            switch (e.getCode()) {
                case LEFT:  moveSelection(-1); e.consume(); break;
                case RIGHT: moveSelection(1); e.consume(); break;
                case UP:    moveSelection(-4); e.consume(); break;
                case DOWN:  moveSelection(4); e.consume(); break;
                case ADD: case PLUS: case EQUALS:
                    changeSelectedQty(1); e.consume(); break;
                case SUBTRACT: case MINUS:
                    changeSelectedQty(-1); e.consume(); break;
                case ENTER: validateSale(); e.consume(); break;
                default: break;
            }
        });
    }

    private void info(String msg) {
        Alert a = new Alert(Alert.AlertType.INFORMATION, msg, ButtonType.OK);
        a.setHeaderText(null); a.showAndWait();
    }
    private void error(Exception e) {
        e.printStackTrace();
        Alert a = new Alert(Alert.AlertType.ERROR, String.valueOf(e.getMessage()), ButtonType.OK);
        a.setHeaderText("Erreur"); a.showAndWait();
    }
}
