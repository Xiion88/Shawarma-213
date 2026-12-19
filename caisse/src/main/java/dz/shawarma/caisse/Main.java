package dz.shawarma.caisse;

import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;
import javafx.scene.text.Font;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Caisse Shawarma +213 V2 — phases 1+2.
 * Vente (5 categories, Pack & Promotion vide au depart), journal, produits,
 * stock/recettes, rapports,
 * sauvegarde automatique, reglages, calculatrice. 100 % hors ligne.
 * Lancement : java -Xmx512m --module-path <javafx>/lib --add-modules javafx.controls
 *             -cp classes:lib/sqlite-jdbc.jar dz.shawarma.caisse.Main
 * Test sans interface : ... Main --selftest [dossier]
 */
public class Main extends Application {
    // Theme unique : Verre iOS (liquide). Les anciens themes ont ete supprimes
    // a la demande du proprietaire ; toute ancienne valeur stockee sous la cle
    // "theme" est normalisee vers celle-ci au demarrage (voir applyTheme).
    private static final String THEME = "verre-ios";

    // ---------------- Impression : jamais bloquante ----------------
    // Regle absolue : une vente est d'abord enregistree en base, le panneau
    // ticket est remis a zero, et seulement ensuite l'impression du ticket
    // client est envoyee, hors du thread JavaFX. Imprimante absente/eteinte/
    // sans papier, pilote en erreur, exception quelconque : rien ne remonte,
    // rien ne bloque, au plus un message discret non modal.
    interface PrintBackend {
        void print(String jobName, String text, int rollMm) throws Exception;
    }
    static final class PrintJob {
        final String name, text; final int rollMm;
        PrintJob(String name, String text, int rollMm) {
            this.name = name; this.text = text; this.rollMm = rollMm;
        }
    }
    static final class PrintResult {
        int attempted, succeeded;
        final List<String> failures = new ArrayList<>();
    }
    /** File d'impression unique, thread daemon : un pilote lent/gele ne gele
     *  jamais la caisse. */
    private static final ExecutorService PRINT_EXECUTOR =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "caisse-impression");
                t.setDaemon(true);
                return t;
            });
    private static final PrintBackend SYSTEM_PRINT_BACKEND = Main::printWithSystemPrinter;

    /** Envoi synchrone isole par travail : aucune exception ne s'echappe. */
    static PrintResult dispatchPrintJobs(List<PrintJob> jobs, PrintBackend backend) {
        PrintResult result = new PrintResult();
        if (jobs == null) return result;
        for (PrintJob job : jobs) {
            if (job == null) continue;
            result.attempted++;
            try {
                if (backend == null) throw new IllegalStateException("Imprimante indisponible");
                backend.print(job.name, job.text, job.rollMm);
                result.succeeded++;
            } catch (Throwable t) { // imprimante absente, hors ligne, sans papier, pilote...
                result.failures.add(job.name + " : " + t);
            }
        }
        return result;
    }
    /** Impression desactivee = zero tentative, zero appel au backend. */
    static PrintResult dispatchPrintJobsIfEnabled(boolean enabled, List<PrintJob> jobs,
                                                  PrintBackend backend) {
        return enabled ? dispatchPrintJobs(jobs, backend) : new PrintResult();
    }
    static CompletableFuture<PrintResult> dispatchPrintJobsAsync(List<PrintJob> jobs,
                                                                 PrintBackend backend) {
        return CompletableFuture.supplyAsync(() -> dispatchPrintJobs(jobs, backend),
                PRINT_EXECUTOR);
    }
    /** Impression reelle via le pilote Windows (imprimante par defaut, XP-470B
     *  quand elle est branchee). Appelee uniquement hors du thread JavaFX. */
    private static void printWithSystemPrinter(String jobName, String text, int rollMm)
            throws Exception {
        javax.print.PrintService service =
                javax.print.PrintServiceLookup.lookupDefaultPrintService();
        if (service == null)
            throw new IllegalStateException("Aucune imprimante disponible");
        String[] lines = (text == null ? "" : text).split("\n", -1);
        double widthPt = Math.max(40, rollMm) / 25.4 * 72.0;
        float fontSize = (float) Math.max(7.0, Math.min(11.0,
                (widthPt - 12.0) / (largeurChars(rollMm) * 0.60)));
        double lineHeight = fontSize * 1.25;
        double heightPt = Math.max(72.0, lines.length * lineHeight + 24.0);
        java.awt.print.Paper paper = new java.awt.print.Paper();
        paper.setSize(widthPt, heightPt);
        paper.setImageableArea(6, 6, Math.max(10, widthPt - 12), Math.max(10, heightPt - 12));
        java.awt.print.PageFormat format = new java.awt.print.PageFormat();
        format.setPaper(paper);
        format.setOrientation(java.awt.print.PageFormat.PORTRAIT);
        java.awt.print.PrinterJob job = java.awt.print.PrinterJob.getPrinterJob();
        job.setPrintService(service);
        job.setJobName(jobName);
        job.setPrintable((graphics, pageFormat, pageIndex) -> {
            if (pageIndex > 0) return java.awt.print.Printable.NO_SUCH_PAGE;
            java.awt.Graphics2D g = (java.awt.Graphics2D) graphics;
            g.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 10)
                    .deriveFont(fontSize));
            g.setColor(java.awt.Color.BLACK);
            double y = pageFormat.getImageableY() + fontSize;
            for (String line : lines) {
                g.drawString(line, (float) pageFormat.getImageableX(), (float) y);
                y += lineHeight;
            }
            return java.awt.print.Printable.PAGE_EXISTS;
        }, format);
        job.print(); // peut etre lent si l'imprimante est hors ligne : thread dedie
    }

    private Db db;
    private Stage stage;
    private Scene scene;
    private BorderPane root;
    private Label clockLabel, userLabel, statusLabel;
    private PauseTransition statusHide;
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
    private final Deque<Integer> undoStack = new ArrayDeque<>(); // ajouts ticket, pour Ctrl+Z
    private Stage calcStage;
    private Stage infoStage; private Button infoButton;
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
                    + " (attendu [8, 2, 6, 5, 0] sur base fraiche, Pack vide)");
            if (produits.size() == 21 && !Arrays.equals(parCat, new int[]{8, 2, 6, 5, 0}))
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
            // Ajout dans une categorie choisie (Poutines = 1) : doit y apparaitre.
            int poutineId = db.ajouterProduit("Produit test poutine", 321, 1, null, true);
            boolean dansPoutines = false;
            for (Db.Produit pr : db.produits(true))
                if (pr.id == poutineId && pr.categorie == 1) dansPoutines = true;
            System.out.println("SELFTEST ajout Poutines id=" + poutineId + " categorie1=" + dansPoutines);
            if (!dansPoutines) throw new IllegalStateException("produit ajoute absent de Poutines");
            db.setSetting("theme", THEME);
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
            if (rap.achatsDepenses != 9000 || rap.achatsNombre != 2)
                throw new IllegalStateException("rapport achats incorrect: " + rap.achatsDepenses);
            // ---- Achats quotidiens : depense libre + lie stock + bilan ----
            double painAvantDepense = db.ingredient(pain.id).quantite;
            int achatGaz = db.ajouterAchat(LocalDate.now(), "Gaz", "Autre", 2, "pièce", 500,
                    "Fournisseur Gaz", "", null, "Admin");
            Db.Achat gaz = db.achatParId(achatGaz);
            System.out.println("SELFTEST achat depense Gaz 2x500=" + gaz.coutTotal
                    + " stockLie=" + gaz.stockLie()
                    + " painInchange=" + (db.ingredient(pain.id).quantite == painAvantDepense));
            if (gaz.coutTotal != 1000 || gaz.stockLie()
                    || db.ingredient(pain.id).quantite != painAvantDepense)
                throw new IllegalStateException("achat depense libre incorrect");
            double pouletQteAvant = db.ingredient(poulet.id).quantite;   // 9.8
            double pouletCoutAvant = db.ingredient(poulet.id).coutUnitaire; // 800
            int achatPoulet = db.ajouterAchat(LocalDate.now(), "", "Ingrédients", 2, "", 900,
                    "Fournisseur Test", "", poulet.id, "Admin");
            Db.Ingredient pouletApres = db.ingredient(poulet.id);
            double coutAttendu = (pouletQteAvant * pouletCoutAvant + 1800) / (pouletQteAvant + 2);
            System.out.println("SELFTEST achat stock poulet qte=" + pouletApres.quantite
                    + " cout=" + pouletApres.coutUnitaire + " (attendu " + coutAttendu + ")"
                    + " totalJour=" + db.totalAchats(LocalDate.now(), LocalDate.now(), null));
            if (Math.abs(pouletApres.quantite - (pouletQteAvant + 2)) > 0.001
                    || Math.abs(pouletApres.coutUnitaire - coutAttendu) > 0.001
                    || db.totalAchats(LocalDate.now(), LocalDate.now(), null) != 11800
                    || db.achats(LocalDate.now(), LocalDate.now(), "Gaz").size() != 1
                    || db.totalAchats(LocalDate.now().minusDays(1), LocalDate.now(), "Gaz") != 1000)
                throw new IllegalStateException("achat stock / historique incorrect");
            // Edition puis suppression d'une depense libre
            db.modifierAchat(achatGaz, LocalDate.now(), "Gaz", "Autre", 3, "pièce", 500,
                    "Fournisseur Gaz", "modifié", null, "Admin");
            if (db.achatParId(achatGaz).coutTotal != 1500
                    || db.totalAchats(LocalDate.now(), LocalDate.now(), null) != 12300)
                throw new IllegalStateException("edition achat incorrecte");
            db.supprimerAchat(achatGaz, "Admin");
            // Suppression d'un achat stock : inversion exacte qte + cout
            db.supprimerAchat(achatPoulet, "Admin");
            Db.Ingredient pouletInverse = db.ingredient(poulet.id);
            System.out.println("SELFTEST inversion achat poulet qte=" + pouletInverse.quantite
                    + " cout=" + pouletInverse.coutUnitaire
                    + " totalJour=" + db.totalAchats(LocalDate.now(), LocalDate.now(), null));
            if (Math.abs(pouletInverse.quantite - pouletQteAvant) > 0.001
                    || Math.abs(pouletInverse.coutUnitaire - pouletCoutAvant) > 0.001
                    || db.totalAchats(LocalDate.now(), LocalDate.now(), null) != 9000)
                throw new IllegalStateException("inversion achat stock incorrecte");
            // Stock deja consomme : suppression refusee, rien ne bouge
            int achatPain = db.ajouterAchat(LocalDate.now(), "", "Ingrédients", 10, "", 10,
                    "Fournisseur Test", "", pain.id, "Admin");
            db.mouvementStock(pain.id, "sortie", 10, "Test consommation", "Admin");
            boolean suppressionRefusee = false;
            try { db.supprimerAchat(achatPain, "Admin"); }
            catch (IllegalStateException ex) { suppressionRefusee = true;
                System.out.println("SELFTEST suppression achat consomme refusee : " + ex.getMessage()); }
            if (!suppressionRefusee || db.achatParId(achatPain) == null)
                throw new IllegalStateException("suppression achat consomme non refusee");
            db.mouvementStock(pain.id, "entree", 10, "Test retour stock", "Admin");
            db.supprimerAchat(achatPain, "Admin");
            // Achats finaux du jour (visibles sur la capture de test)
            Db.Ingredient canettesIng = null;
            for (Db.Ingredient i : db.ingredients()) if (i.nom.equals("Canettes")) canettesIng = i;
            db.ajouterAchat(LocalDate.now(), "Légumes du marché", "Autre", 1, "paquet", 1200,
                    "Marché", "", null, "Admin");
            db.ajouterAchat(LocalDate.now(), "", "Boissons", 24, "", 60,
                    "Fournisseur Test", "", canettesIng.id, "Admin");
            Db.Rapport rapAchats = db.rapport(LocalDate.now(), LocalDate.now());
            Db.Bilan bilanJourTest = db.bilan(LocalDate.now(), LocalDate.now());
            System.out.println("SELFTEST achats jour total=" + bilanJourTest.achats
                    + " (attendu 11640) rapportAchats=" + rapAchats.achatsDepenses
                    + " ventes=" + bilanJourTest.ventes
                    + " difference=" + bilanJourTest.difference());
            if (bilanJourTest.achats != 11640 || rapAchats.achatsDepenses != 11640
                    || bilanJourTest.ventes != rapAchats.ca
                    || Math.abs(bilanJourTest.difference()
                            - (bilanJourTest.ventes - 11640)) > 0.001)
                throw new IllegalStateException("total achats / bilan jour incorrect");
            // Bilan isole : ventes 10000 - achats 3500 = +6500 ; negatif ensuite
            File dirBilan = new File(dir, "bilan-test"); dirBilan.mkdirs();
            try (java.sql.Connection c = java.sql.DriverManager.getConnection(
                    "jdbc:sqlite:" + new File(dirBilan, "caisse.db").getAbsolutePath());
                 java.sql.Statement st = c.createStatement()) {
                st.execute("CREATE TABLE ventes(id INTEGER PRIMARY KEY AUTOINCREMENT,"
                        + "date_heure TEXT NOT NULL, vendeur TEXT NOT NULL, total INTEGER NOT NULL,"
                        + "recu INTEGER NOT NULL, monnaie INTEGER NOT NULL,"
                        + "annulee INTEGER NOT NULL DEFAULT 0)");
                st.execute("INSERT INTO ventes(date_heure,vendeur,total,recu,monnaie) VALUES('"
                        + LocalDate.now() + " 10:00:00','Vendeur 1',10000,10000,0)");
                st.execute("INSERT INTO ventes(date_heure,vendeur,total,recu,monnaie) VALUES('"
                        + LocalDate.now().minusDays(1) + " 10:00:00','Vendeur 1',1000,1000,0)");
            }
            Db dbBilan = new Db(dirBilan);
            dbBilan.ajouterAchat(LocalDate.now(), "Article test", "Autre", 1, "pièce", 3500,
                    "", "", null, "Admin");
            dbBilan.ajouterAchat(LocalDate.now().minusDays(1), "Article test", "Autre", 1,
                    "pièce", 2000, "", "", null, "Admin");
            Db.Bilan bilanPos = dbBilan.bilan(LocalDate.now(), LocalDate.now());
            Db.Bilan bilanNeg = dbBilan.bilan(LocalDate.now().minusDays(1),
                    LocalDate.now().minusDays(1));
            System.out.println("SELFTEST bilan ventes=" + bilanPos.ventes + " achats="
                    + bilanPos.achats + " difference=" + bilanPos.difference()
                    + " (attendu +6500) ; hier difference=" + bilanNeg.difference()
                    + " (attendu -1000)");
            if (bilanPos.ventes != 10000 || bilanPos.achats != 3500
                    || bilanPos.difference() != 6500 || bilanNeg.difference() != -1000)
                throw new IllegalStateException("bilan ventes-achats incorrect");
            dbBilan.close();
            // Sauvegarde : automatique SANS aucune configuration (pas de
            // dossier externe choisi), locale dans <donnees>/sauvegardes,
            // rotation 7, restauration avec copie de securite.
            db.setSetting("dossier_sauvegarde", "");
            String autoLocale = db.sauvegardeAuto(true);
            File dossierBackup = db.dossierSauvegardesLocales();
            System.out.println("SELFTEST sauvegarde auto sans config=" + autoLocale
                    + " existe=" + (autoLocale != null && new File(autoLocale).isFile())
                    + " dossier=" + dossierBackup.getAbsolutePath());
            if (autoLocale == null || !new File(autoLocale).isFile())
                throw new IllegalStateException("sauvegarde auto locale sans config absente");
            File derniere = null;
            for (int i = 0; i < 8; i++) derniere = db.sauvegarderVers(dossierBackup);
            File[] copies = dossierBackup.listFiles((d2, n) -> n.startsWith("caisse-") && n.endsWith(".zip"));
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
            // ---- Ticket client (format unique, sans numero de commande) ----
            Db.Vente v1 = db.vente(id);
            String ticketClient = texteTicketClient(v1, 80);
            System.out.println("SELFTEST ticket client:\n" + ticketClient);
            if (!ticketClient.contains("SHAWARMA +213") || !ticketClient.contains("TOTAL")
                    || !ticketClient.contains("1450 DA") || !ticketClient.contains("Monnaie")
                    || !ticketClient.contains("550 DA") || !ticketClient.contains("Merci")
                    || ticketClient.contains("Commande"))
                throw new IllegalStateException("ticket client incorrect");
            for (String ligne : texteTicketClient(v1, 58).split("\n"))
                if (ligne.length() > 32) throw new IllegalStateException("ticket client 58mm trop large: " + ligne);
            System.out.println("SELFTEST ticket client OK (largeurs 58/80 respectees)");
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
            // ---- Modification du prix d'un produit existant (admin, Produits) ----
            Db.Vente avantPrix = db.vente(id);
            int ancienTotal = avantPrix.total;
            int ancienPrixLigne = avantPrix.lignes.get(0).prix;
            db.modifierPrixProduit(sandwichId, 400);
            Db.Produit sandwichApres = db.produit(sandwichId);
            int idNouveauPrix = db.enregistrerVente("Vendeur 1", Arrays.asList(
                    new Db.Ligne(sandwichId, sandwichApres.nom, sandwichApres.prix, 1)), 500);
            Db.Vente apresPrix = db.vente(id);
            Db.Vente venteNouveauPrix = db.vente(idNouveauPrix);
            System.out.println("SELFTEST modification prix sandwich 350->" + sandwichApres.prix
                    + " nouvelle vente total=" + venteNouveauPrix.total
                    + " ancienne vente total=" + apresPrix.total
                    + " ancienne ligne prix=" + apresPrix.lignes.get(0).prix);
            if (sandwichApres.prix != 400 || venteNouveauPrix.total != 400
                    || venteNouveauPrix.lignes.get(0).prix != 400
                    || apresPrix.total != ancienTotal
                    || apresPrix.lignes.get(0).prix != ancienPrixLigne)
                throw new IllegalStateException("modification prix / historique incorrect");
            boolean prixZeroRefuse = false;
            try { db.modifierPrixProduit(sandwichId, 0); }
            catch (IllegalArgumentException ex) { prixZeroRefuse = true; }
            if (!prixZeroRefuse || db.produit(sandwichId).prix != 400)
                throw new IllegalStateException("prix zero non refuse");
            // ---- Especes rapides cumulatives (500/1000/2000) ----
            int recuCumule = ajouterEspecesRapides(0, 2000);
            recuCumule = ajouterEspecesRapides(recuCumule, 2000);
            int monnaieCumulee = recuCumule - 3600;
            int recuMixte = ajouterEspecesRapides(
                    ajouterEspecesRapides(ajouterEspecesRapides(0, 2000), 1000), 500);
            System.out.println("SELFTEST especes cumulatives 2000+2000=" + recuCumule
                    + " monnaie sur total 3600=" + monnaieCumulee
                    + " ; 2000+1000+500=" + recuMixte);
            if (recuCumule != 4000 || monnaieCumulee != 400 || recuMixte != 3500)
                throw new IllegalStateException("especes rapides non cumulatives");
            // ---- Pack & Promotion (5e categorie, vide au depart) ----
            // Un pack = UNE ligne au prix fixe du pack, composition en texte
            // libre ; jamais la somme des prix des composants.
            String compositionPack = "2× Sandwich shawarma + 1 Plat shawarma Arabia"
                    + " + 2 Boissons + Sauce toumia";
            int packId = db.ajouterProduit("Pack semaine", 1200, 4, null, true, compositionPack);
            Db.Produit pack = db.produit(packId);
            System.out.println("SELFTEST pack id=" + packId + " categorie=" + pack.categorie
                    + " prix=" + pack.prix + " composition=" + pack.composition);
            if (pack.categorie != 4 || pack.prix != 1200
                    || !compositionPack.equals(pack.composition))
                throw new IllegalStateException("pack mal enregistre");
            int idPack = db.enregistrerVente("Vendeur 1", Arrays.asList(
                    new Db.Ligne(packId, pack.nom, pack.prix, 1, pack.composition)), 2000);
            Db.Vente ventePack = db.vente(idPack);
            System.out.println("SELFTEST vente pack total=" + ventePack.total
                    + " lignes=" + ventePack.lignes.size()
                    + " monnaie=" + ventePack.monnaie);
            if (ventePack.total != 1200 || ventePack.lignes.size() != 1
                    || ventePack.lignes.get(0).prix != 1200
                    || !compositionPack.equals(ventePack.lignes.get(0).composition))
                throw new IllegalStateException("vente pack incorrecte (une ligne, prix unique)");
            String ticketPack = texteTicketClient(ventePack, 80);
            if (!ticketPack.contains("Pack semaine") || !ticketPack.contains("1200 DA")
                    || !ticketPack.contains("Sauce toumia"))
                throw new IllegalStateException("ticket pack sans composition");
            for (String ligne : texteTicketClient(ventePack, 58).split("\n"))
                if (ligne.length() > 32)
                    throw new IllegalStateException("ticket pack 58mm trop large: " + ligne);
            Db.Rapport rapPack = db.rapport(LocalDate.now(), LocalDate.now());
            Db.Agregat catPack = null;
            for (Db.Agregat a : rapPack.parCategorie)
                if ("Pack & Promotion".equals(a.nom)) catPack = a;
            System.out.println("SELFTEST rapport Pack & Promotion qte="
                    + (catPack == null ? -1 : catPack.quantite)
                    + " CA=" + (catPack == null ? -1 : catPack.ca));
            if (catPack == null || catPack.quantite != 1 || catPack.ca != 1200)
                throw new IllegalStateException("rapport categorie Pack incorrect");
            int attPack = db.mettreEnAttente(Arrays.asList(
                    new Db.Ligne(packId, pack.nom, pack.prix, 1, pack.composition)), 0, null);
            Db.TicketAttente attentePack = db.ticketsAttente().get(0);
            if (!compositionPack.equals(attentePack.lignes.get(0).composition))
                throw new IllegalStateException("composition perdue en attente");
            db.supprimerAttente(attPack);
            db.modifierPrixProduit(packId, 1300);
            Db.Vente ventePackApres = db.vente(idPack);
            System.out.println("SELFTEST prix pack 1200->" + db.produit(packId).prix
                    + " ancienne vente ligne=" + ventePackApres.lignes.get(0).prix);
            if (db.produit(packId).prix != 1300 || ventePackApres.total != 1200
                    || ventePackApres.lignes.get(0).prix != 1200)
                throw new IllegalStateException("historique pack modifie par le prix");
            // Migration ancienne base sans colonne composition
            File dirAncienPack = new File(dir, "ancienne-base-pack"); dirAncienPack.mkdirs();
            try (java.sql.Connection c = java.sql.DriverManager.getConnection(
                    "jdbc:sqlite:" + new File(dirAncienPack, "caisse.db").getAbsolutePath());
                 java.sql.Statement st = c.createStatement()) {
                st.execute("CREATE TABLE produits(id INTEGER PRIMARY KEY AUTOINCREMENT,"
                        + "nom TEXT NOT NULL, prix INTEGER NOT NULL, categorie INTEGER NOT NULL,"
                        + "image TEXT, actif INTEGER NOT NULL DEFAULT 1, ordre INTEGER NOT NULL DEFAULT 0)");
                st.execute("CREATE TABLE reglages(cle TEXT PRIMARY KEY, valeur TEXT)");
                st.execute("INSERT INTO reglages VALUES('categories_v2','1')");
                st.execute("INSERT INTO produits(nom,prix,categorie,actif,ordre)"
                        + " VALUES('Sandwich shawarma',350,0,1,0)");
                // Ancienne table achats : ingredient obligatoire, sans article
                st.execute("CREATE TABLE ingredients(id INTEGER PRIMARY KEY AUTOINCREMENT,"
                        + "nom TEXT NOT NULL UNIQUE, unite TEXT NOT NULL DEFAULT 'kg',"
                        + "quantite REAL NOT NULL DEFAULT 0, seuil REAL NOT NULL DEFAULT 0,"
                        + "cout_unitaire REAL NOT NULL DEFAULT 0)");
                st.execute("INSERT INTO ingredients(nom,unite,quantite,cout_unitaire)"
                        + " VALUES('Poulet shawarma','kg',5,800)");
                st.execute("CREATE TABLE achats(id INTEGER PRIMARY KEY AUTOINCREMENT,"
                        + "date_heure TEXT NOT NULL, fournisseur TEXT,"
                        + "ingredient_id INTEGER NOT NULL REFERENCES ingredients(id),"
                        + "quantite REAL NOT NULL, cout_total REAL NOT NULL)");
                st.execute("INSERT INTO achats(date_heure,fournisseur,ingredient_id,quantite,cout_total)"
                        + " VALUES('" + LocalDate.now() + " 08:00:00','Ancien fournisseur',1,5,4000)");
            }
            Db dbAncienPack = new Db(dirAncienPack);
            Db.Produit ancienProd = dbAncienPack.produits(false).get(0);
            int packMigId = dbAncienPack.ajouterProduit("Pack semaine", 1200, 4, null, true,
                    compositionPack);
            System.out.println("SELFTEST migration composition: ancien produit composition='"
                    + ancienProd.composition + "' categorie=" + ancienProd.categorie
                    + " pack ajoute categorie=" + dbAncienPack.produit(packMigId).categorie);
            if (!"".equals(ancienProd.composition) || ancienProd.categorie != 0
                    || dbAncienPack.produit(packMigId).categorie != 4)
                throw new IllegalStateException("migration composition incorrecte");
            java.util.List<Db.Achat> achatsMigres = dbAncienPack.achats(
                    LocalDate.now(), LocalDate.now(), null);
            int achatLibreMig = dbAncienPack.ajouterAchat(LocalDate.now(), "Gaz", "Autre",
                    1, "pièce", 500, "", "", null, "Admin");
            System.out.println("SELFTEST migration achats: ancien article="
                    + (achatsMigres.isEmpty() ? "absent" : achatsMigres.get(0).article
                            + "/" + achatsMigres.get(0).unite + "/" + achatsMigres.get(0).prixUnitaire)
                    + " achat libre apres migration id=" + achatLibreMig
                    + " total=" + dbAncienPack.totalAchats(LocalDate.now(), LocalDate.now(), null));
            if (achatsMigres.size() != 1 || !"Poulet shawarma".equals(achatsMigres.get(0).article)
                    || !"kg".equals(achatsMigres.get(0).unite)
                    || achatsMigres.get(0).prixUnitaire != 800
                    || dbAncienPack.totalAchats(LocalDate.now(), LocalDate.now(), null) != 4500)
                throw new IllegalStateException("migration ancienne table achats incorrecte");
            dbAncienPack.close();
            // Migration ancienne base (ventes sans remise) : doit s'ouvrir et vendre
            File dirAncienne = new File(dir, "ancienne-base"); dirAncienne.mkdirs();
            Class.forName("org.sqlite.JDBC");
            try (java.sql.Connection c = java.sql.DriverManager.getConnection(
                    "jdbc:sqlite:" + new File(dirAncienne, "caisse.db").getAbsolutePath());
                 java.sql.Statement st = c.createStatement()) {
                st.execute("CREATE TABLE ventes(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                        "date_heure TEXT NOT NULL, vendeur TEXT NOT NULL, total INTEGER NOT NULL," +
                        "recu INTEGER NOT NULL, monnaie INTEGER NOT NULL, annulee INTEGER NOT NULL DEFAULT 0)");
                st.execute("INSERT INTO ventes(date_heure,vendeur,total,recu,monnaie) VALUES('" +
                        LocalDate.now() + " 10:00:00','Vendeur 1',350,500,150)");
            }
            Db dbAncienne = new Db(dirAncienne);
            Db.Vente ancienne = dbAncienne.vente(1);
            int idMig = dbAncienne.enregistrerVente("Vendeur 1", Arrays.asList(
                    new Db.Ligne("Canettes", 100, 1)), 100);
            System.out.println("SELFTEST migration ancienne base: ancienne vente id=" + ancienne.id +
                    " total=" + ancienne.total + " nouvelle vente id=" + idMig);
            if (ancienne.total != 350 || dbAncienne.vente(idMig).total != 100)
                throw new IllegalStateException("migration ancienne base incorrecte");
            dbAncienne.close();
            // ---- Sauvegarde complete : pack + composition + photo jointe,
            // USB absente non bloquante, restauration aller-retour ----
            File imagesDir = db.dossierImages(); imagesDir.mkdirs();
            File photoPack = new File(imagesDir, "pack-semaine-test.jpg");
            Files.write(photoPack.toPath(), "photo-pack-test".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Db.Produit packPhoto = db.produit(packId);
            db.modifierProduit(packId, packPhoto.nom, packPhoto.prix, 4,
                    photoPack.getName(), true, compositionPack);
            // Dossier externe configure mais absent (USB debranchee)
            db.setSetting("dossier_sauvegarde",
                    new File(dir, "usb-absente").getAbsolutePath());
            Db.ResultatSauvegarde resUsb = db.sauvegarderMaintenant();
            String autoUsbAbsente = db.sauvegardeAuto(true); // ne doit pas planter
            System.out.println("SELFTEST USB absente : locale=" + resUsb.locale.getName()
                    + " externe=" + resUsb.externe
                    + " avertissement=" + (resUsb.avertissement != null)
                    + " autoFermeture=" + (autoUsbAbsente != null)
                    + " statutExterne=" + db.getSetting("sauvegarde_externe_statut", ""));
            if (!resUsb.locale.isFile() || resUsb.externe != null
                    || resUsb.avertissement == null || autoUsbAbsente == null)
                throw new IllegalStateException("USB absente : locale ou avertissement incorrect");
            db.setSetting("dossier_sauvegarde", "");
            // Archive contient base + photo ; restauration les ramene
            File archiveComplete = db.sauvegarderMaintenant().locale;
            boolean zipDb = false, zipPhoto = false;
            try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(archiveComplete)) {
                zipDb = zf.getEntry("caisse.db") != null;
                zipPhoto = zf.getEntry("images/" + photoPack.getName()) != null;
            }
            int nbProduitsArchive = db.produits(true).size();
            int totalJournalArchive = db.vente(idPack).total;
            double totalAchatsArchive = db.totalAchats(LocalDate.now(), LocalDate.now(), null);
            int nbAchatsArchive = db.achats(LocalDate.now(), LocalDate.now(), null).size();
            db.ajouterProduit("Produit a perdre", 777, 0, null, true);
            photoPack.delete();
            File securiteComplete = db.restaurer(archiveComplete);
            Db.Produit packRestaure = db.produit(packId);
            boolean photoRevenue = photoPack.isFile()
                    && "photo-pack-test".equals(new String(Files.readAllBytes(
                            photoPack.toPath()), java.nio.charset.StandardCharsets.UTF_8));
            System.out.println("SELFTEST archive complete zipDb=" + zipDb + " zipPhoto=" + zipPhoto
                    + " pack=" + (packRestaure == null ? "absent" : packRestaure.nom
                            + "/" + packRestaure.prix + "/" + packRestaure.categorie)
                    + " compositionOK=" + (packRestaure != null
                            && compositionPack.equals(packRestaure.composition))
                    + " photoRevenue=" + photoRevenue
                    + " produits=" + db.produits(true).size() + "/" + nbProduitsArchive
                    + " journalPack=" + db.vente(idPack).total + "/" + totalJournalArchive
                    + " achats=" + db.totalAchats(LocalDate.now(), LocalDate.now(), null)
                    + "/" + totalAchatsArchive + " nbAchats="
                    + db.achats(LocalDate.now(), LocalDate.now(), null).size()
                    + "/" + nbAchatsArchive
                    + " securite=" + securiteComplete.getName());
            if (!zipDb || !zipPhoto || packRestaure == null || packRestaure.categorie != 4
                    || !compositionPack.equals(packRestaure.composition) || !photoRevenue
                    || db.produits(true).size() != nbProduitsArchive
                    || db.vente(idPack).total != totalJournalArchive
                    || db.totalAchats(LocalDate.now(), LocalDate.now(), null) != totalAchatsArchive
                    || db.achats(LocalDate.now(), LocalDate.now(), null).size() != nbAchatsArchive
                    || !securiteComplete.isFile())
                throw new IllegalStateException("sauvegarde/restauration complete incorrecte");
            Db.Cloture z = db.cloturerJournee(LocalDate.now(), 2000, "Admin");
            System.out.println("SELFTEST cloture Z date=" + z.date + " CA=" + z.ca
                    + " achats=" + z.achats + " (attendu 11640)"
                    + " especes=" + z.especesAttendues + " historique=" + db.clotures().size());
            if (z.achats != 11640 || db.clotures().get(0).achats != 11640)
                throw new IllegalStateException("achats cloture Z incorrects");
            boolean achatClotureRefuse = false;
            try { db.ajouterAchat(LocalDate.now(), "Gaz", "Autre", 1, "pièce", 500,
                    "", "", null, "Admin"); }
            catch (IllegalStateException ex) { achatClotureRefuse = true;
                System.out.println("SELFTEST achat jour cloture refuse : " + ex.getMessage()); }
            if (!achatClotureRefuse)
                throw new IllegalStateException("achat apres cloture non refuse");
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
        loadFonts(); // police par defaut facon iOS (Inter, OFL) avant toute scene
        this.stage = stage;
        String dataEnv = System.getenv("CAISSE_DATA_DIR");
        db = (dataEnv != null && !dataEnv.isEmpty()) ? new Db(new File(dataEnv)) : new Db();
        db.sauvegardeAuto(false); // sauvegarde quotidienne automatique toujours active, jamais bloquante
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
        if (catEnv != null && catEnv.matches("[1-5]")) currentCategory = Integer.parseInt(catEnv) - 1;
        String tileEnv = System.getenv("CAISSE_TILE"); // capture de test : tuile preselectionnee
        if (tileEnv != null && tileEnv.matches("[0-9]")) selectedTile = Integer.parseInt(tileEnv);
        scene = new Scene(root, winW, winH);
        applyTheme();
        stage.setTitle("Caisse Shawarma +213");
        Image icon = loadImage("caisse-icon.png"); // icone fenetre/barre des taches (style iOS 3D)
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
        if ("1".equals(System.getenv("CAISSE_INFO"))) showInfoDialog(); // capture de test
        // Capture d'ecran de test : CAISSE_SCREENSHOT=/chemin/image.png
        String shot = System.getenv("CAISSE_SCREENSHOT");
        if (shot != null && !shot.isEmpty()) {
            Timeline t = new Timeline(new KeyFrame(Duration.seconds(2), e -> {
                try {
                    Scene cible = (infoStage != null && infoStage.isShowing())
                            ? infoStage.getScene() : scene; // capture dialogue Info si ouvert
                    javafx.scene.image.WritableImage img = cible.snapshot(null);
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
        // Icone de l'application (style iOS 3D, coins transparents), pas
        // l'ancien logo brut du magasin.
        Image logo = loadImage("caisse-icon.png");
        if (logo != null) {
            ImageView iv = new ImageView(logo);
            iv.setFitWidth(44); iv.setFitHeight(44); iv.setPreserveRatio(true);
            iv.setSmooth(true);
            bar.getChildren().add(iv);
        }
        Label title = new Label("SHAWARMA +213"); title.getStyleClass().add("title");
        Label sub = new Label("ORIGINAL TASTE"); sub.getStyleClass().add("subtitle");
        searchField = new TextField();
        searchField.setPromptText("Rechercher…");
        searchField.setTooltip(new Tooltip("Rechercher (Ctrl+F)"));
        searchField.getStyleClass().add("search");
        searchField.setPrefWidth(260);
        searchField.textProperty().addListener((o, a, b) -> { if ("vente".equals(currentScreen)) refreshGrid(); });
        Region spacer = new Region(); HBox.setHgrow(spacer, Priority.ALWAYS);
        userLabel = new Label(); userLabel.getStyleClass().add("user");
        clockLabel = new Label(); clockLabel.getStyleClass().add("clock");
        statusLabel = new Label();
        statusLabel.setWrapText(true); statusLabel.setMaxWidth(460);
        statusLabel.setAlignment(Pos.CENTER_RIGHT);
        statusLabel.setVisible(false); statusLabel.setManaged(false);
        VBox right = new VBox(2, userLabel, clockLabel, statusLabel);
        right.setAlignment(Pos.CENTER_RIGHT);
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
    /** Message discret et NON modal (barre du haut, disparait tout seul) :
     *  confirmation de vente, impression indisponible... Ne bloque jamais. */
    private void showStatus(String msg, boolean warning) {
        if (statusLabel == null) return;
        statusLabel.setText(msg);
        statusLabel.setStyle("-fx-font-size: 13px; -fx-font-weight: bold; -fx-text-fill: "
                + (warning ? "#ffb347" : "#8ff0a4") + ";");
        statusLabel.setVisible(true); statusLabel.setManaged(true);
        if (statusHide != null) statusHide.stop();
        statusHide = new PauseTransition(Duration.seconds(warning ? 15 : 8));
        statusHide.setOnFinished(e -> {
            statusLabel.setVisible(false); statusLabel.setManaged(false);
        });
        statusHide.play();
    }
    /** Envoie des travaux d'impression sans jamais bloquer ni faire echouer
     *  l'appelant. En cas d'echec : un seul message discret non modal. */
    private void imprimerSansBloquer(List<PrintJob> jobs, String messageSucces,
                                     String messageEchec) {
        try {
            dispatchPrintJobsAsync(jobs, SYSTEM_PRINT_BACKEND).whenComplete((result, ex) -> {
                try {
                    Platform.runLater(() -> {
                        if (ex != null || result == null || !result.failures.isEmpty())
                            showStatus(messageEchec, true);
                        else if (messageSucces != null) showStatus(messageSucces, false);
                    });
                } catch (Throwable ignored) { } // interface en fermeture : rien a signaler
            });
        } catch (Throwable t) { // file refusee, etc. : la caisse continue
            showStatus(messageEchec, true);
        }
    }
    private boolean impressionActive() {
        try { return db.getBool("impression_active"); }
        catch (Throwable t) { return false; } // dans le doute : ne pas imprimer
    }

    // ---------------- Barre laterale ----------------
    private VBox buildSidebar() {
        VBox side = new VBox();
        side.getStyleClass().add("sidebar");
        side.setPrefWidth(130);
        // Icone propre a chaque destination, sans numero de touche affiche
        // (le raccourci reste actif, rappele en infobulle).
        String[][] items = {{"vente", "Vente", "F1"}, {"journal", "Journal", "F2"},
                {"produits", "Produits", "F3"}, {"stock", "Stock", "F4"},
                {"rapport", "Rapport", "F5"}, {"calcul", "Calcul.", "F9"},
                {"reglages", "Réglages", "F12"}};
        for (String[] it : items) {
            Button b = new Button(it[1], icon(it[0], 34));
            b.setContentDisplay(ContentDisplay.TOP);
            b.setGraphicTextGap(4);
            b.setTooltip(new Tooltip(it[1] + " (" + it[2] + ")"));
            b.setWrapText(true); b.setAlignment(Pos.CENTER);
            b.getStyleClass().add("side-btn");
            b.setMaxWidth(Double.MAX_VALUE);
            b.setUserData(it[0]);
            b.setOnAction(e -> { if ("calcul".equals(it[0])) showCalculator(); else showScreen(it[0]); });
            sideButtons.add(b);
            side.getChildren().add(b);
        }
        // Info (i dans un cercle) en bas de la barre : ouvre la fenetre
        // « Informations » (createur de l'application), sans changer d'ecran.
        Region sideSpacer = new Region();
        VBox.setVgrow(sideSpacer, Priority.ALWAYS);
        infoButton = new Button("Info", icon("info", 34));
        infoButton.setContentDisplay(ContentDisplay.TOP);
        infoButton.setGraphicTextGap(4);
        infoButton.setTooltip(new Tooltip("Informations"));
        infoButton.setWrapText(true); infoButton.setAlignment(Pos.CENTER);
        infoButton.getStyleClass().add("side-btn");
        infoButton.setMaxWidth(Double.MAX_VALUE);
        infoButton.setUserData("info");
        infoButton.setOnAction(e -> showInfoDialog());
        sideButtons.add(infoButton);
        side.getChildren().addAll(sideSpacer, infoButton);
        return side;
    }

    /** Fenetre « Informations » : createur de l'application et coordonnees.
     *  Verre iOS, Echap ou « Fermer » pour sortir, focus rendu au bouton Info. */
    private void showInfoDialog() {
        if (infoStage != null && infoStage.isShowing()) { infoStage.toFront(); return; }
        VBox box = new VBox(8);
        box.getStyleClass().add("info-box");
        box.setAlignment(Pos.CENTER);
        box.setPadding(new Insets(26, 30, 24, 30));
        box.setPrefWidth(420);
        Image appIcon = loadImage("caisse-icon.png");
        if (appIcon != null) {
            ImageView iv = new ImageView(appIcon);
            iv.setFitWidth(84); iv.setFitHeight(84); iv.setPreserveRatio(true);
            iv.setSmooth(true);
            box.getChildren().add(iv);
        }
        Label app = new Label("Caisse Shawarma +213");
        app.getStyleClass().add("info-app");
        Label titre = new Label("Informations");
        titre.getStyleClass().add("info-titre");
        Label createurLabel = new Label("Créateur de l'application");
        createurLabel.getStyleClass().add("info-label");
        Label createur = new Label("Ouadah Bensalah Nassim");
        createur.getStyleClass().add("info-createur");
        GridPane contacts = new GridPane();
        contacts.setHgap(16); contacts.setVgap(7);
        contacts.setAlignment(Pos.CENTER);
        String[][] lignes = {{"Téléphone", "+213779111021"},
                {"E-mail", "Xiion@icloud.com"}, {"Ville", "OUED RHIOU"}};
        for (int i = 0; i < lignes.length; i++) {
            Label k = new Label(lignes[i][0]); k.getStyleClass().add("info-label");
            Label v = new Label(lignes[i][1]); v.getStyleClass().add("info-valeur");
            contacts.add(k, 0, i); contacts.add(v, 1, i);
        }
        Label muse = new Label("MUSE AI");
        muse.getStyleClass().add("info-muse");
        Button fermer = new Button("Fermer");
        fermer.getStyleClass().add("btn-primary");
        fermer.setPrefWidth(170);
        VBox.setMargin(createurLabel, new Insets(12, 0, 0, 0));
        VBox.setMargin(contacts, new Insets(10, 0, 4, 0));
        VBox.setMargin(muse, new Insets(8, 0, 6, 0));
        box.getChildren().addAll(app, titre, createurLabel, createur, contacts, muse, fermer);
        Stage d = new Stage();
        infoStage = d;
        d.setTitle("Informations");
        d.initOwner(stage);
        d.setResizable(false);
        Image icon = loadImage("caisse-icon.png");
        if (icon != null) d.getIcons().add(icon);
        Scene sc = new Scene(box);
        sc.getStylesheets().addAll(scene.getStylesheets());
        sc.setOnKeyPressed(e -> { if (e.getCode() == KeyCode.ESCAPE) d.close(); });
        fermer.setOnAction(e -> d.close());
        d.setOnHidden(e -> { // focus rendu au bouton Info (sauf fermeture de l'app)
            try { if (infoButton != null && stage.isShowing()) infoButton.requestFocus(); }
            catch (Exception ignored) { }
        });
        d.setScene(sc);
        d.show();
        fermer.requestFocus();
    }
    private void updateStockBadge() {
        try {
            int n = db.alertesStock().size();
            for (Button b : sideButtons)
                if ("stock".equals(b.getUserData()))
                    b.setText(n > 0 ? "Stock (" + n + ")" : "Stock");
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
            case "vente": root.setCenter(buildSaleScreen()); focusSelectedTileLater(); break;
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
        HBox cats = new HBox(8);
        cats.setPadding(new Insets(10, 12, 6, 12));
        catButtons.clear();
        for (int i = 0; i < Db.CATEGORIES.length; i++) {
            final int idx = i;
            String[] catIcons = {"cat-sandwichs", "cat-poutines", "cat-plats", "cat-boissons",
                    "cat-pack"};
            Button b = new Button(Db.CATEGORIES[i],
                    icon(catIcons[Math.min(i, catIcons.length - 1)], 20));
            b.setContentDisplay(ContentDisplay.LEFT);
            b.setGraphicTextGap(4);
            // 5 categories dans la zone produits (jamais sur le ticket) :
            // largeurs proportionnelles aux libelles, police cat-btn reduite,
            // aucun texte casse a 1280x800 comme a 1920x1080.
            double[] catWidths = {156, 96, 118, 198, 154};
            b.setPrefWidth(catWidths[Math.min(i, catWidths.length - 1)]);
            b.setWrapText(true);
            b.setTooltip(new Tooltip(Db.CATEGORIES[i] + " (Ctrl+" + (i + 1) + ")"));
            b.getStyleClass().add("cat-btn");
            b.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(b, Priority.ALWAYS);
            b.setOnAction(e -> { currentCategory = idx; selectedTile = 0; refreshGrid(); focusSelectedTileLater(); });
            catButtons.add(b); cats.getChildren().add(b);
        }
        // Barre des categories limitee a la zone des produits : elle ne doit
        // jamais s'etendre au-dessus du panneau ticket (blanc) a droite.
        grid = new GridPane();
        grid.setHgap(14); grid.setVgap(14);
        grid.setPadding(new Insets(14, 16, 16, 16));
        // Catalogue centre dans sa zone : air autour des cartes, pas de
        // photos collees bord a bord.
        grid.setAlignment(Pos.CENTER);
        gridScroll = new ScrollPane(grid);
        gridScroll.setFitToWidth(true);
        gridScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        gridScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER); // tactile : reactive dans layoutTiles
        gridScroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        // Tuiles responsives : toute la categorie (max 8) tient sur un ecran, sans scroll.
        gridScroll.widthProperty().addListener((o, a, b) -> layoutTiles());
        gridScroll.heightProperty().addListener((o, a, b) -> layoutTiles());
        VBox centre = new VBox(cats, gridScroll);
        VBox.setVgrow(gridScroll, Priority.ALWAYS);
        pane.setCenter(centre);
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
                        : p.nom.toLowerCase(Locale.ROOT).contains(q)
                          || (p.composition != null
                              && p.composition.toLowerCase(Locale.ROOT).contains(q));
                if (match) {
                    grid.add(buildTile(p), col, row);
                    if (++col == 4) { col = 0; row++; }
                }
            }
        } catch (Exception e) { error(e); }
        if (tileNodes.isEmpty()) {
            if (q.isEmpty() && currentCategory == 4) {
                // Pack & Promotion demarre vide, a dessein.
                Label titre = new Label("Aucun pack pour le moment");
                titre.setStyle("-fx-text-fill: white; -fx-font-size: 22px;"
                        + " -fx-font-family: \"Inter SemiBold\", \"Inter\", sans-serif;"
                        + " -fx-font-weight: 600;");
                Label texte = new Label("Ajoutez un pack hebdomadaire ou une promotion"
                        + " depuis Produits : un nom, sa composition"
                        + " (ex. 2\u00d7 sandwich + plat + toumia + boissons) et un prix unique.");
                texte.setStyle("-fx-text-fill: #d7e8df; -fx-font-size: 15px;");
                texte.setWrapText(true); texte.setMaxWidth(520);
                texte.setAlignment(Pos.CENTER);
                VBox vide = new VBox(12, icon("cat-pack", 72), titre, texte);
                vide.setAlignment(Pos.CENTER);
                GridPane.setColumnSpan(vide, 4);
                grid.add(vide, 0, 0);
            } else {
                Label none = new Label(q.isEmpty()
                        ? "Aucun produit dans cette catégorie."
                        : "Aucun produit ne correspond à la recherche.");
                none.setStyle("-fx-text-fill: white; -fx-font-size: 16px;");
                GridPane.setColumnSpan(none, 4);
                grid.add(none, 0, 0);
            }
        }
        if (selectedTile >= tileNodes.size()) selectedTile = 0;
        if (selectedTile < 0) selectedTile = 0;
        applyTileSelection();
        layoutTiles();
        Platform.runLater(this::layoutTiles);
    }

    private VBox buildTile(Db.Produit p) {
        VBox tile = new VBox(6);
        tile.getStyleClass().add("tile");
        Image img = p.image == null ? null : loadImage(p.image);
        if (img == null && p.categorie == 4) { // pack sans photo : icone cadeau
            try (InputStream in = getClass().getResourceAsStream("/icons/cat-pack.png")) {
                if (in != null) img = new Image(in);
            } catch (Exception ignored) { }
        }
        ImageView iv = new ImageView(img);
        iv.setPreserveRatio(false);
        iv.setSmooth(true);
        // Photo aux coins arrondis (clip, dimensionne dans layoutTiles)
        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.setArcWidth(28); clip.setArcHeight(28);
        iv.setClip(clip);
        tile.getChildren().add(iv);
        Label price = new Label(p.prix + " DA");
        price.getStyleClass().add("price-band");
        price.setMaxWidth(Double.MAX_VALUE);
        price.setPrefHeight(26); price.setMinHeight(26);
        Label name = new Label(p.nom);
        name.getStyleClass().add("name");
        name.setWrapText(true);
        name.setMinWidth(0); // sinon la largeur mini = texte sur 1 ligne, pas de retour
        name.setTextOverrun(javafx.scene.control.OverrunStyle.CLIP);
        boolean aComposition = p.composition != null && !p.composition.trim().isEmpty();
        name.setPrefHeight(aComposition ? 22 : 44);
        name.setMinHeight(aComposition ? 22 : 44);
        name.setAlignment(Pos.TOP_LEFT);
        tile.getChildren().addAll(price, name);
        if (aComposition) {
            // Contenu du pack, en petit sous le nom (texte libre de l'admin).
            Label composition = new Label(p.composition.trim());
            composition.getStyleClass().add("tile-composition");
            composition.setWrapText(true);
            composition.setMinWidth(0);
            composition.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
            composition.setPrefHeight(50); composition.setMinHeight(50);
            composition.setAlignment(Pos.TOP_LEFT);
            tile.getChildren().add(composition);
            Tooltip.install(tile, new Tooltip(p.nom + " — " + p.prix + " DA\n" + p.composition.trim()));
        }
        final int idx = tileNodes.size();
        // Tuile focusable au clavier : le focus reel et la selection restent synchronises.
        tile.setFocusTraversable(true);
        tile.focusedProperty().addListener((o, was, is) -> {
            if (is) { selectedTile = idx; applyTileSelection(); }
        });
        tile.setOnMouseClicked(e -> {
            selectedTile = idx; applyTileSelection(); tile.requestFocus(); addToTicket(p);
        });
        tileNodes.add(tile); tileImages.add(iv); tileProducts.add(p);
        return tile;
    }

    /** Surligne la tuile selectionnee (anneau orange concentrique, voir CSS .tile.selected). */
    private void applyTileSelection() {
        for (int i = 0; i < tileNodes.size(); i++) {
            tileNodes.get(i).getStyleClass().remove("selected");
            if (i == selectedTile) tileNodes.get(i).getStyleClass().add("selected");
        }
    }
    /** Selectionne une tuile (index boucle sur la liste) et lui donne le focus clavier. */
    private void selectTile(int index, boolean focus) {
        int n = tileNodes.size();
        if (n == 0) return;
        selectedTile = ((index % n) + n) % n;
        applyTileSelection();
        if (focus) tileNodes.get(selectedTile).requestFocus();
    }
    /** A l'arrivee sur la vente / au changement de categorie : focus sur la tuile selectionnee. */
    private void focusSelectedTileLater() {
        Platform.runLater(() -> {
            if (!"vente".equals(currentScreen)) return;
            if (tileNodes.isEmpty()) { // page vide (Pack) : focus sur sa categorie
                if (currentCategory >= 0 && currentCategory < catButtons.size())
                    catButtons.get(currentCategory).requestFocus();
                return;
            }
            if (selectedTile < 0 || selectedTile >= tileNodes.size()) selectedTile = 0;
            applyTileSelection();
            tileNodes.get(selectedTile).requestFocus();
        });
    }
    /**
     * Tab / Shift+Tab sur la vente : tuile suivante / precedente, en boucle.
     * Depuis un champ de saisie ou un bouton, Tab ramene d'abord sur la tuile
     * selectionnee (sortie du champ), les Tab suivants avancent.
     */
    private void moveSelectionTab(boolean backward) {
        if (tileNodes.isEmpty()) return;
        Node focus = scene.getFocusOwner();
        if (tileNodes.contains(focus)) selectTile(selectedTile + (backward ? -1 : 1), true);
        else selectTile(selectedTile, true);
    }
    /** Fleches dans la grille 4 colonnes, avec boucle (wrap) sur les bords. */
    private void moveSelectionArrow(KeyCode code) {
        int n = tileNodes.size();
        if (n == 0) return;
        int i = Math.max(0, Math.min(n - 1, selectedTile));
        int col = i % 4;
        int target;
        switch (code) {
            case RIGHT: target = i + 1; break;                 // boucle via selectTile
            case LEFT:  target = i - 1; break;                 // boucle via selectTile
            case DOWN:  target = (i + 4 < n) ? i + 4 : col;    // bas -> haut de la colonne
            break;
            case UP:
                if (i - 4 >= 0) target = i - 4;
                else { target = col; while (target + 4 < n) target += 4; } // haut -> bas de la colonne
                break;
            default: return;
        }
        selectTile(target, true);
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
        gridScroll.setVbarPolicy(db.getBool("mode_tactile")
                ? ScrollPane.ScrollBarPolicy.AS_NEEDED : ScrollPane.ScrollBarPolicy.NEVER);
        if (db.getBool("mode_tactile")) {
            tileW = 300; tileH = 380;
        } else {
            // Catalogue compact et centre : cartes ~172px a 1280x800,
            // plafond 205px sur grand ecran (jamais perdu, jamais geant).
            // padding grille 16+16, 3 espaces de 14 entre 4 colonnes
            tileW = Math.min(205, Math.floor((availW - 32 - 42) / 4) - 8);
            double maxH = Math.floor((availH - 30 - 14) / 2);
            tileH = Math.min(maxH, Math.floor(tileW * 1.24));
            tileW = Math.max(120, tileW); tileH = Math.max(160, tileH);
        }
        // Retrait tuile 9 par cote (bordure 2,5 reservee + padding 6,5) :
        // la photo remplit exactement la zone de contenu, dans tous les etats.
        double imgW = tileW - 18;
        for (int i = 0; i < tileNodes.size(); i++) {
            VBox t = tileNodes.get(i);
            // Tuile avec composition (pack) : nom 22 + composition 50 + espace.
            double texteH = t.getChildren().size() > 3 ? 22 + 50 + 6 : 44;
            double imgH = Math.max(56, tileH - 18 - 12 - 26 - texteH);
            t.setPrefSize(tileW, tileH); t.setMinSize(tileW, tileH); t.setMaxSize(tileW, tileH);
            ImageView iv = tileImages.get(i);
            iv.setFitWidth(imgW); iv.setFitHeight(imgH);
            if (iv.getClip() instanceof javafx.scene.shape.Rectangle) {
                javafx.scene.shape.Rectangle clip =
                        (javafx.scene.shape.Rectangle) iv.getClip();
                clip.setWidth(imgW); clip.setHeight(imgH);
            }
            // Nom sur 2 lignes max, jamais tronque par des points de suspension
            Label name = (Label) t.getChildren().get(2);
            name.setPrefWidth(imgW); name.setMaxWidth(imgW);
            if (t.getChildren().size() > 3) {
                Label composition = (Label) t.getChildren().get(3);
                composition.setPrefWidth(imgW); composition.setMaxWidth(imgW);
            }
        }
        grid.setPrefWidth(availW);
        grid.setMinHeight(Math.max(0, availH - 4)); // centre verticalement dans la zone produits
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

    // ---------------- Icones destinations ----------------
    // Squircle iOS degrade + glyphe blanc (resources/icons/*.png 192px, genere par
    // generate-icons.py) : lisible sur le theme Verre iOS, y compris bouton actif
    // orange/dore. Remplace l'affichage des numeros de touches de fonction ;
    // les raccourcis clavier restent inchanges (rappeles en infobulle).
    private final Map<String, Image> iconCache = new HashMap<>();
    private ImageView icon(String name, double size) {
        Image img = iconCache.computeIfAbsent(name, n -> {
            try (InputStream in = getClass().getResourceAsStream("/icons/" + n + ".png")) {
                return in == null ? null : new Image(in);
            } catch (Exception e) { return null; }
        });
        if (img == null) return null;
        ImageView iv = new ImageView(img);
        iv.setFitWidth(size); iv.setFitHeight(size); iv.setPreserveRatio(true);
        iv.setSmooth(true);
        return iv;
    }

    // ---------------- Ticket ----------------
    private Label recuLabel() {
        Label l = new Label("Reçu :", icon("recu", 22));
        l.getStyleClass().add("label");
        l.setGraphicTextGap(6);
        l.setTooltip(new Tooltip("Montant reçu (F6)"));
        return l;
    }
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
        Button remiseBtn = new Button("Remise % / DA", icon("remise", 22));
        remiseBtn.setTooltip(new Tooltip("Remise (F7)"));
        remiseBtn.getStyleClass().add("btn-ghost"); remiseBtn.setMaxWidth(Double.MAX_VALUE);
        remiseBtn.setOnAction(e -> showRemiseDialog());
        Button mettreAttente = new Button("Mettre en attente", icon("attente", 22));
        mettreAttente.setTooltip(new Tooltip("Mettre en attente (F8)"));
        mettreAttente.getStyleClass().add("btn-ghost"); mettreAttente.setMaxWidth(Double.MAX_VALUE);
        mettreAttente.setStyle("-fx-font-size: 13px;");
        mettreAttente.setOnAction(e -> mettreTicketEnAttente());
        attenteBtn = new Button("Tickets en attente", icon("attente", 22));
        attenteBtn.setTooltip(new Tooltip("Tickets en attente (F8)"));
        attenteBtn.getStyleClass().add("btn-ghost"); attenteBtn.setMaxWidth(Double.MAX_VALUE);
        attenteBtn.setStyle("-fx-font-size: 13px;");
        attenteBtn.setOnAction(e -> showAttenteDialog());
        Button valider = new Button("VALIDER");
        valider.setTooltip(new Tooltip("Valider (Entrée)"));
        valider.getStyleClass().add("btn-primary"); valider.setMaxWidth(Double.MAX_VALUE);
        valider.setOnAction(e -> validateSale());
        Button annuler = new Button("Annuler");
        annuler.setTooltip(new Tooltip("Annuler (Échap)"));
        annuler.getStyleClass().add("btn-ghost"); annuler.setMaxWidth(Double.MAX_VALUE);
        annuler.setOnAction(e -> cancelTicket(true));
        HBox especes = new HBox(8);
        for (int montant : new int[]{500, 1000, 2000}) {
            Button cash = new Button("+ " + montant);
            cash.getStyleClass().add("cash-btn");
            cash.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(cash, Priority.ALWAYS);
            // Cumulatif : chaque appui AJOUTE au recu (ex. total 3600,
            // client donne 4000 : 2000 + 2000). Saisie manuelle inchangee :
            // taper remplace, l'appui suivant ajoute a la valeur tapee.
            cash.setTooltip(new Tooltip("Ajouter " + montant + " DA au reçu (cumulatif)"));
            cash.setOnAction(e -> {
                recuField.setText(String.valueOf(ajouterEspecesRapides(parseRecu(), montant)));
                updateMonnaie();
            });
            especes.getChildren().add(cash);
        }
        panel.getChildren().addAll(h, scroll, new Separator(), remiseLabel, totalLabel,
                recuLabel(), recuField, especes, monnaieLabel, remiseBtn,
                new HBox(8, mettreAttente, attenteBtn), valider, annuler);
        HBox.setHgrow(mettreAttente, Priority.ALWAYS); HBox.setHgrow(attenteBtn, Priority.ALWAYS);
        if (db.getBool("impression_active")) {
            Button print = new Button("Imprimer le ticket");
            print.getStyleClass().add("btn-ghost"); print.setMaxWidth(Double.MAX_VALUE);
            print.setOnAction(e -> {
                if (ticket.isEmpty()) { info("Le ticket est vide."); return; }
                Db.Vente enCours = new Db.Vente();
                enCours.dateHeure = LocalDateTime.now()
                        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
                enCours.vendeur = currentUser;
                enCours.lignes = new ArrayList<>(ticket.values());
                enCours.total = ticketTotal();
                enCours.recu = parseRecu() > 0 ? parseRecu() : enCours.total;
                enCours.monnaie = Math.max(0, enCours.recu - enCours.total);
                enCours.remise = remiseMontant; enCours.remiseDetail = remiseDetail;
                // Impression du ticket en cours : asynchrone, jamais bloquante,
                // le ticket reste intact meme si l'imprimante est absente.
                try {
                    imprimerSansBloquer(jobTicket(enCours), "Ticket envoyé à l'impression.",
                            "⚠ Impression indisponible — ticket en cours conservé, continuez.");
                } catch (Throwable t) {
                    showStatus("⚠ Impression indisponible — ticket en cours conservé, continuez.", true);
                }
            });
            panel.getChildren().add(print);
        }
        return panel;
    }

    private void addToTicket(Db.Produit p) {
        Db.Ligne l = ticket.get(p.id);
        if (l == null) { ticket.put(p.id, new Db.Ligne(p.id, p.nom, p.prix, 1, p.composition)); ticketProducts.put(p.id, p); }
        else l.quantite++;
        undoStack.push(p.id);
        refreshTicket();
    }
    /** Ctrl+Z : retire 1 unite du dernier produit ajoute, en remontant les ajouts. */
    private void undoLastAdd() {
        while (!undoStack.isEmpty()) {
            Integer key = undoStack.pop();
            Db.Ligne l = ticket.get(key);
            if (l == null) continue; // deja retire a la main : on remonte plus loin
            if (--l.quantite <= 0) { ticket.remove(key); ticketProducts.remove(key); }
            refreshTicket();
            return;
        }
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
            plus.setOnAction(ev -> { l.quantite++; undoStack.push(e.getKey()); refreshTicket(); });
            HBox row2 = new HBox(8, minus, plus);
            VBox ligneBox = new VBox(4, row1);
            if (l.composition != null && !l.composition.trim().isEmpty()) {
                Label composition = new Label(l.composition.trim());
                composition.getStyleClass().add("ticket-composition");
                composition.setWrapText(true);
                ligneBox.getChildren().add(composition);
            }
            ligneBox.getChildren().add(row2);
            ticketBox.getChildren().add(ligneBox);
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
    /** Especes rapides cumulatives : nouvel recu = recu actuel + montant. */
    static int ajouterEspecesRapides(int recuActuel, int montant) {
        return Math.max(0, recuActuel) + montant;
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
        if (ticket.isEmpty()) { undoStack.clear(); return; }
        if (confirm) {
            Alert a = styleAlert(new Alert(Alert.AlertType.CONFIRMATION,
                    "Annuler la commande en cours ?", ButtonType.YES, ButtonType.NO));
            a.setHeaderText(null);
            if (a.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        }
        ticket.clear(); ticketProducts.clear(); remiseMontant = 0; remiseDetail = null;
        undoStack.clear();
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
            undoStack.clear();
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
                        undoStack.clear();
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
            Db.Vente vente = db.vente(id);
            ticket.clear(); ticketProducts.clear(); remiseMontant = 0; remiseDetail = null;
            undoStack.clear(); recuField.clear(); refreshTicket();
            String confirmation = "Vente enregistrée • Total " + total +
                    " DA • Monnaie " + (recu - total) + " DA";
            // Impression du ticket client : optionnelle, asynchrone, jamais
            // bloquante (vente deja enregistree, panneau deja remis a zero).
            if (impressionActive()) {
                showStatus(confirmation, false);
                imprimerSansBloquer(jobTicket(vente), null,
                        "⚠ Impression indisponible — vente enregistrée, continuez.");
            } else info(confirmation);
        } catch (Exception e) { error(e); }
    }

    // ---------------- Ticket client ----------------
    /** Largeur en caracteres selon le rouleau (58/80/100 mm). */
    static int largeurChars(int rouleauMm) {
        if (rouleauMm <= 58) return 32;
        if (rouleauMm >= 100) return 56;
        return 42;
    }
    private int rouleauMm() {
        try { return Integer.parseInt(db.getSetting("largeur_rouleau", "80")); }
        catch (Exception e) { return 80; }
    }
    private static String centre(String s, int w) {
        if (s.length() >= w) return s;
        int pad = (w - s.length()) / 2;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pad; i++) sb.append(' ');
        return sb.append(s).toString();
    }
    private static String ligneMontant(String gauche, String droite, int w) {
        int espaces = Math.max(1, w - gauche.length() - droite.length());
        StringBuilder sb = new StringBuilder(gauche);
        for (int i = 0; i < espaces; i++) sb.append(' ');
        return sb.append(droite).toString();
    }
    private static String repete(char c, int w) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < w; i++) sb.append(c);
        return sb.toString();
    }
    /** "2026-12-19 02:15:30" -> "19/12/2026  02:15" (et heure seule si besoin). */
    private static String dateTicket(String dateHeure) {
        if (dateHeure == null || dateHeure.length() < 16) return dateHeure == null ? "" : dateHeure;
        return dateHeure.substring(8, 10) + "/" + dateHeure.substring(5, 7) + "/"
                + dateHeure.substring(0, 4) + "  " + dateHeure.substring(11, 16);
    }
    /** Decoupe un texte en lignes de largeur max, sur les espaces. */
    private static List<String> decoupe(String texte, int largeur) {
        List<String> out = new ArrayList<>();
        StringBuilder ligne = new StringBuilder();
        for (String mot : texte.split("\\s+")) {
            if (ligne.length() > 0 && ligne.length() + 1 + mot.length() > largeur) {
                out.add(ligne.toString()); ligne.setLength(0);
            }
            if (ligne.length() > 0) ligne.append(' ');
            ligne.append(mot);
            while (ligne.length() > largeur) {
                out.add(ligne.substring(0, largeur));
                ligne.delete(0, largeur);
            }
        }
        if (ligne.length() > 0) out.add(ligne.toString());
        return out;
    }
    /** Ticket remis au client : articles, prix, total, recu, monnaie. */
    static String texteTicketClient(Db.Vente v, int rouleauMm) {
        int w = largeurChars(rouleauMm);
        StringBuilder sb = new StringBuilder();
        sb.append(centre("SHAWARMA +213", w)).append('\n');
        sb.append(centre("ORIGINAL TASTE", w)).append('\n');
        sb.append(repete('-', w)).append('\n');
        sb.append(centre(dateTicket(v.dateHeure) + "   " + v.vendeur, w)).append('\n');
        if (v.annulee) sb.append(centre("*** ANNULÉE ***", w)).append('\n');
        sb.append(repete('-', w)).append('\n');
        int brut = 0;
        for (Db.Ligne l : v.lignes) {
            brut += l.sousTotal();
            sb.append(ligneMontant(l.quantite + " x " + l.produit, l.sousTotal() + " DA", w)).append('\n');
            if (l.composition != null && !l.composition.trim().isEmpty())
                for (String part : decoupe(l.composition.trim(), w - 2))
                    sb.append("  ").append(part).append('\n');
        }
        if (v.remise > 0) {
            sb.append(ligneMontant("Sous-total", brut + " DA", w)).append('\n');
            sb.append(ligneMontant("Remise" + (v.remiseDetail == null ? "" : " (" + v.remiseDetail + ")"),
                    "-" + v.remise + " DA", w)).append('\n');
        }
        sb.append(repete('-', w)).append('\n');
        sb.append(ligneMontant("TOTAL", v.total + " DA", w)).append('\n');
        sb.append(ligneMontant("Reçu", v.recu + " DA", w)).append('\n');
        sb.append(ligneMontant("Monnaie", v.monnaie + " DA", w)).append('\n');
        sb.append(repete('-', w)).append('\n');
        sb.append(centre("Merci ! À bientôt", w)).append('\n');
        return sb.toString();
    }

    /** Le travail d'impression du ticket client (un seul ticket). */
    private List<PrintJob> jobTicket(Db.Vente vente) {
        return Arrays.asList(new PrintJob("Ticket SHAWARMA +213",
                texteTicketClient(vente, rouleauMm()), rouleauMm()));
    }
    /** Apercu texte du ticket (impression reelle XP-470B branchee avec le
     *  papier ; en attendant, apercu texte). */
    private String apercuImpression(List<String> jobs) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < jobs.size(); i++) {
            if (i > 0) sb.append("\n✂ - - - - - - - - - - - - - - - - - - -\n\n");
            sb.append(jobs.get(i));
        }
        sb.append("\n(Impression XP-470B : ").append(jobs.size())
          .append(" ticket")
          .append(", rouleau ").append(rouleauMm())
          .append(" mm — branchement finalisé quand le papier sera là.)");
        return sb.toString();
    }
    /** Reimpression du ticket client : asynchrone, jamais bloquante ;
     *  apercu seulement si l'impression est desactivee. */
    private void printTicket(Db.Vente vente) {
        if (vente == null) { info("Sélectionnez d'abord un ticket."); return; }
        if (impressionActive())
            imprimerSansBloquer(jobTicket(vente), "Ticket envoyé à l'impression.",
                    "⚠ Impression indisponible — le journal reste utilisable.");
        else
            info(apercuImpression(Arrays.asList(texteTicketClient(vente, rouleauMm())))
                    + "\nImpression désactivée dans Réglages : aperçu seulement.");
    }
    /** Ticket test des Réglages : apercu du ticket client d'exemple. */
    private void printTicketTest() {
        Db.Vente exemple = new Db.Vente();
        exemple.id = 0;
        exemple.dateHeure = java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        exemple.vendeur = currentUser;
        exemple.lignes = Arrays.asList(
                new Db.Ligne("Sandwich shawarma", 350, 2),
                new Db.Ligne("Tacos mixte", 700, 1),
                new Db.Ligne("Canettes", 100, 2));
        exemple.total = 1600; exemple.recu = 2000; exemple.monnaie = 400;
        info("Ticket test :\n\n" + apercuImpression(Arrays.asList(texteTicketClient(exemple, rouleauMm()))));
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
            sb.append("SHAWARMA +213 — ticket N°").append(v.id).append("\n")
              .append(v.dateHeure).append(" • ").append(v.vendeur)
              .append(v.annulee ? " • ANNULÉE" : "").append("\n\n");
            for (Db.Ligne l : v.lignes) {
                sb.append(l.quantite).append(" × ").append(l.produit)
                  .append("   ").append(l.sousTotal()).append(" DA\n");
                if (l.composition != null && !l.composition.trim().isEmpty())
                    sb.append("    ").append(l.composition.trim()).append("\n");
            }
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
            Alert a = styleAlert(new Alert(Alert.AlertType.CONFIRMATION,
                    "Annuler le ticket N°" + v.id + " ? Il restera visible dans l'historique.",
                    ButtonType.YES, ButtonType.NO));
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
        pane.setPadding(new Insets(14, 20, 14, 20));
        Label h = new Label("Produits — ajouter / modifier (admin)");
        h.setStyle("-fx-text-fill: white; -fx-font-size: 24px; -fx-font-weight: bold;");
        TableView<Db.Produit> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<Db.Produit, String> cNom = new TableColumn<>("Nom");
        cNom.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().nom));
        TableColumn<Db.Produit, String> cPrix = new TableColumn<>("Prix");
        cPrix.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().prix + " DA"));
        TableColumn<Db.Produit, String> cCat = new TableColumn<>("Catégorie");
        cCat.setCellValueFactory(cd -> new SimpleStringProperty(
                cd.getValue().categorie >= 0 && cd.getValue().categorie < Db.CATEGORIES.length
                        ? Db.CATEGORIES[cd.getValue().categorie] : "Autre"));
        TableColumn<Db.Produit, String> cActif = new TableColumn<>("Actif");
        cActif.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().actif ? "Oui" : "Non"));
        table.getColumns().addAll(cNom, cPrix, cCat, cActif);
        Runnable reload = () -> {
            try { table.setItems(FXCollections.observableArrayList(db.produits(false))); }
            catch (Exception e) { error(e); }
        };
        // Formulaire
        TextField nom = new TextField(); nom.setPromptText("Nom du produit");
        TextField prix = new TextField(); prix.setPromptText("Ex. 400");
        prix.getStyleClass().add("price-field");
        prix.setTooltip(new Tooltip("Prix de vente actuel, en dinars (DA)"));
        // Pas rapide de 50 DA, sans masquer la saisie libre du prix exact.
        Button prixMoins = new Button("− 50");
        Button prixPlus = new Button("+ 50");
        prixMoins.getStyleClass().add("price-step");
        prixPlus.getStyleClass().add("price-step");
        prixMoins.setTooltip(new Tooltip("Retirer 50 DA"));
        prixPlus.setTooltip(new Tooltip("Ajouter 50 DA"));
        Label prixDa = new Label("DA"); prixDa.getStyleClass().add("price-da");
        HBox prixRow = new HBox(8, prixMoins, prix, prixPlus, prixDa);
        prixRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(prix, Priority.ALWAYS);
        java.util.function.IntConsumer pasPrix = delta -> {
            int actuel = parsePrixDa(prix.getText());
            int nouveauPrix = Math.max(50, (actuel > 0 ? actuel : 0) + delta);
            prix.setText(String.valueOf(nouveauPrix));
            prix.requestFocus(); prix.selectAll();
        };
        prixMoins.setOnAction(e -> pasPrix.accept(-50));
        prixPlus.setOnAction(e -> pasPrix.accept(50));
        // Choix EXPLICITE de la categorie : les 5 pages de vente, en
        // pastilles visibles (icone + nom), pas un menu deroulant cache.
        // L'index choisi est exactement Db.CATEGORIES / produits.categorie.
        ToggleGroup catGroup = new ToggleGroup();
        List<ToggleButton> catPills = new ArrayList<>();
        String[] catIconsForm = {"cat-sandwichs", "cat-poutines", "cat-plats", "cat-boissons",
                "cat-pack"};
        GridPane catGrid = new GridPane(); catGrid.setHgap(8); catGrid.setVgap(8);
        for (int i = 0; i < Db.CATEGORIES.length; i++) {
            ToggleButton pill = new ToggleButton(Db.CATEGORIES[i],
                    icon(catIconsForm[Math.min(i, catIconsForm.length - 1)], 22));
            pill.setContentDisplay(ContentDisplay.LEFT); pill.setGraphicTextGap(6);
            pill.getStyleClass().addAll("cat-btn", "form-cat");
            pill.setToggleGroup(catGroup); pill.setUserData(i);
            pill.setMaxWidth(Double.MAX_VALUE); pill.setWrapText(true);
            pill.setTooltip(new Tooltip("Page de vente : " + Db.CATEGORIES[i]));
            GridPane.setHgrow(pill, Priority.ALWAYS);
            catGrid.add(pill, i % 2, i / 2);
            catPills.add(pill);
        }
        catPills.get(0).setSelected(true);
        // Toujours une categorie choisie : re-cliquer la pastille active ne la deselectionne pas.
        catGroup.selectedToggleProperty().addListener((o, a, b) -> {
            if (b == null && a != null) a.setSelected(true);
            for (ToggleButton pill : catPills) {
                pill.getStyleClass().remove("active");
                if (pill.isSelected()) pill.getStyleClass().add("active");
            }
        });
        catPills.get(0).getStyleClass().add("active");
        // Fleches : deplacer le choix entre les 5 pastilles (grille 2 colonnes, en boucle).
        catGrid.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            int n = catPills.size();
            int cur = catGroup.getSelectedToggle() == null ? 0
                    : (Integer) catGroup.getSelectedToggle().getUserData();
            int nxt = -1;
            switch (e.getCode()) {
                case RIGHT: nxt = (cur + 1) % n; break;
                case LEFT: nxt = (cur + n - 1) % n; break;
                case DOWN: nxt = (cur + 2) % n; break;
                case UP: nxt = (cur + n - 2) % n; break;
                default: break;
            }
            if (nxt >= 0) { catPills.get(nxt).setSelected(true); catPills.get(nxt).requestFocus(); e.consume(); }
        });
        // Composition libre : surtout pour un pack (contenu melange, prix
        // unique fixe ci-dessus, jamais calcule depuis les composants).
        TextArea composition = new TextArea();
        composition.setPromptText("Ex. 2× Sandwich shawarma + 1 Plat Arabia + 2 Boissons + Sauce toumia");
        composition.setWrapText(true);
        composition.setPrefRowCount(3);
        composition.setPrefHeight(46);
        composition.setTooltip(new Tooltip(
                "Contenu du pack / description libre, affiche sur la tuile et le ticket"));
        CheckBox actif = new CheckBox("Actif (visible à la vente)");
        actif.setSelected(true);
        actif.setStyle("-fx-text-fill: white; -fx-font-size: 15px;");
        Label photoLabel = new Label("Photo : aucune (optionnel)");
        photoLabel.setStyle("-fx-text-fill: #d7e8df; -fx-font-size: 14px;");
        final String[] photoName = {null};
        final Integer[] editingId = {null};
        Button choisirPhoto = new Button("Choisir photo…");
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
        Label fh = new Label("Ajouter / modifier un produit"); fh.getStyleClass().add("h");
        Label adminNotice = new Label(isAdmin
                ? "Produit existant : changez le prix, puis enregistrez."
                : "Lecture seule : modification réservée à l'administrateur.");
        adminNotice.getStyleClass().add("admin-notice");
        adminNotice.setWrapText(true);
        Button enregistrerPrix = new Button("Enregistrer le prix");
        enregistrerPrix.getStyleClass().add("btn-primary");
        enregistrerPrix.setMaxWidth(Double.MAX_VALUE);
        enregistrerPrix.setDisable(true);
        enregistrerPrix.setTooltip(new Tooltip(
                "Applique le nouveau prix aux prochaines ventes, sans changer l'historique"));
        Button nouveau = new Button("Nouveau produit");
        nouveau.setOnAction(e -> {
            editingId[0] = null; nom.clear(); prix.clear(); composition.clear();
            actif.setSelected(true);
            catPills.get(0).setSelected(true);
            photoName[0] = null; photoLabel.setText("Photo : aucune (optionnel)");
            fh.setText("Ajouter un produit");
            enregistrerPrix.setDisable(true);
            table.getSelectionModel().clearSelection();
        });
        Button enregistrer = new Button("Enregistrer le produit");
        enregistrer.setMaxWidth(Double.MAX_VALUE);
        enregistrer.setOnAction(e -> {
            if (!isAdmin) { info("Réservé à l'administrateur."); return; }
            try {
                String n = nom.getText().trim();
                int p = parsePrixDa(prix.getText());
                if (n.isEmpty()) { info("Entrez le nom du produit."); nom.requestFocus(); return; }
                if (p <= 0) {
                    info("Prix invalide : entrez un montant entier supérieur à 0 DA (ex. 400).");
                    prix.requestFocus(); prix.selectAll(); return;
                }
                int c = catGroup.getSelectedToggle() == null ? 0
                        : (Integer) catGroup.getSelectedToggle().getUserData();
                if (editingId[0] == null)
                    db.ajouterProduit(n, p, c, photoName[0], actif.isSelected(), composition.getText());
                else db.modifierProduit(editingId[0], n, p, c, photoName[0], actif.isSelected(),
                        composition.getText());
                info("Produit enregistré : " + n + " — " + p + " DA");
                nouveau.fire(); reload.run();
            } catch (Exception ex) { error(ex); }
        });
        enregistrerPrix.setOnAction(e -> {
            if (!isAdmin) { info("Réservé à l'administrateur."); return; }
            if (editingId[0] == null) {
                info("Sélectionnez d'abord un produit existant dans la liste."); return;
            }
            int p = parsePrixDa(prix.getText());
            if (p <= 0) {
                info("Prix invalide : entrez un montant entier supérieur à 0 DA (ex. 400).");
                prix.requestFocus(); prix.selectAll(); return;
            }
            try {
                Db.Produit avant = db.produit(editingId[0]);
                if (avant == null) { info("Produit introuvable : rechargez la liste."); reload.run(); return; }
                db.modifierPrixProduit(editingId[0], p);
                reload.run();
                for (Db.Produit pr : table.getItems())
                    if (pr.id == editingId[0]) {
                        table.getSelectionModel().select(pr);
                        table.scrollTo(pr);
                        break;
                    }
                String msg = "Prix enregistré : " + avant.nom + " — "
                        + avant.prix + " DA → " + p + " DA. "
                        + "Le nouveau prix s'applique aux prochaines ventes.";
                showStatus(msg, false);
                info(msg);
            } catch (Exception ex) { error(ex); }
        });
        prix.setOnAction(e -> { if (!enregistrerPrix.isDisabled()) enregistrerPrix.fire(); });
        table.getSelectionModel().selectedItemProperty().addListener((o, a, p) -> {
            if (p == null) return;
            editingId[0] = p.id; nom.setText(p.nom); prix.setText(String.valueOf(p.prix));
            composition.setText(p.composition == null ? "" : p.composition);
            catPills.get(Math.max(0, Math.min(p.categorie, catPills.size() - 1))).setSelected(true);
            actif.setSelected(p.actif);
            photoName[0] = p.image;
            photoLabel.setText("Photo : " + (p.image == null ? "aucune" : p.image));
            fh.setText("Modifier le produit");
            enregistrerPrix.setDisable(!isAdmin);
        });
        // Vendeur (PIN actif) : consultation seulement. PIN off = isAdmin,
        // donc l'administrateur modifie sans friction ni demande supplementaire.
        if (!isAdmin) {
            nom.setDisable(true); prix.setDisable(true); composition.setDisable(true);
            prixMoins.setDisable(true); prixPlus.setDisable(true);
            for (ToggleButton pill : catPills) pill.setDisable(true);
            actif.setDisable(true); choisirPhoto.setDisable(true);
            enregistrer.setDisable(true); enregistrerPrix.setDisable(true);
            nouveau.setDisable(true);
        }
        VBox form = new VBox(6);
        form.getStyleClass().add("panel"); form.setPrefWidth(420);
        form.setStyle("-fx-padding: 12;"); // 5 categories + composition : tout tient a 800px
        HBox photoRow = new HBox(10, choisirPhoto, actif);
        photoRow.setAlignment(Pos.CENTER_LEFT);
        HBox boutonsRow = new HBox(8, enregistrer, nouveau);
        HBox.setHgrow(enregistrer, Priority.ALWAYS);
        HBox.setHgrow(nouveau, Priority.ALWAYS);
        nouveau.setMaxWidth(Double.MAX_VALUE);
        form.getChildren().addAll(fh, adminNotice, label("Nom du produit"), nom,
                label("Prix (DA) — prix unique pour un pack"), prixRow, enregistrerPrix,
                label("Catégorie — choisissez la page de vente"), catGrid,
                label("Composition / description du pack"), composition,
                photoRow, photoLabel, boutonsRow);
        pane.setTop(h);
        BorderPane.setMargin(table, new Insets(14, 16, 0, 0));
        BorderPane.setMargin(form, new Insets(14, 0, 0, 0));
        pane.setCenter(table); pane.setRight(form);
        reload.run();
        if ("1".equals(System.getenv("CAISSE_SELECT_PRODUIT")) && !table.getItems().isEmpty())
            table.getSelectionModel().select(0); // capture de test : produit existant
        return pane;
    }
    private Label label(String s) { Label l = new Label(s); l.getStyleClass().add("label"); return l; }
    /** Prix DA saisi par l'admin : entier strictement positif.
     *  Accepte les espaces et un suffixe DA ; renvoie -1 si invalide
     *  (vide, zero, negatif, decimal ou texte). */
    private static int parsePrixDa(String s) {
        if (s == null) return -1;
        String v = s.trim().replaceAll("\\s+", "");
        if (v.length() > 2 && v.substring(v.length() - 2).equalsIgnoreCase("DA"))
            v = v.substring(0, v.length() - 2);
        if (!v.matches("[0-9]+")) return -1;
        try {
            long n = Long.parseLong(v);
            return (n > 0 && n <= 10000000) ? (int) n : -1;
        } catch (NumberFormatException e) { return -1; }
    }

    // ---------------- Stock / achats / recettes ----------------
    private static String fmt(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v)
                : String.format(Locale.ROOT, "%.2f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }
    /** Montant signe pour Ventes - Achats : +6500 DA / −500 DA. */
    private static String fmtSigne(double v) {
        return (v >= 0 ? "+" : "−") + fmt(Math.abs(v)) + " DA";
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
        Label h = new Label("Stock — ingrédients, achats du jour et recettes");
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
        TableView<Db.Mouvement> mvtTable = new TableView<>();
        mvtTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        mvtTable.getColumns().addAll(
            colS("Date", m -> m.dateHeure), colS("Ingrédient", m -> m.ingredient),
            colS("Type", m -> m.type), colS("Quantité", m -> fmt(m.quantite)),
            colS("Motif", m -> m.motif == null ? "" : m.motif),
            colS("Utilisateur", m -> m.utilisateur == null ? "" : m.utilisateur));

        // --- Onglets Achats du jour / Historique des achats ---
        // Demarre VIDE (demande proprietaire) : aucun achat pre-rempli,
        // article en texte libre, ingredient de stock en option.
        DatePicker achDate = new DatePicker(LocalDate.now());
        javafx.util.StringConverter<LocalDate> formatDateFr = new javafx.util.StringConverter<LocalDate>() {
            private final DateTimeFormatter f = DateTimeFormatter.ofPattern("dd/MM/yyyy");
            @Override public String toString(LocalDate d) { return d == null ? "" : f.format(d); }
            @Override public LocalDate fromString(String t) {
                try { return LocalDate.parse(t.trim(), f); } catch (Exception e) { return null; }
            }
        };
        achDate.setConverter(formatDateFr);
        TextField achArticle = new TextField();
        achArticle.setPromptText("Article acheté (texte libre)");
        ComboBox<String> achCategorie = new ComboBox<>(
                FXCollections.observableArrayList(Db.CATEGORIES_ACHAT));
        achCategorie.getSelectionModel().select("Autre");
        TextField achQte = new TextField(); achQte.setPromptText("Quantité");
        ComboBox<String> achUnite = new ComboBox<>(FXCollections.observableArrayList(
                "kg", "L", "pièce", "carton", "paquet", "g"));
        achUnite.setEditable(true); achUnite.getSelectionModel().select("pièce");
        TextField achPrix = new TextField(); achPrix.setPromptText("Prix unitaire (DA)");
        Label achTotal = new Label("Total : 0 DA");
        achTotal.setStyle("-fx-text-fill: white; -fx-font-size: 19px; -fx-font-weight: bold;");
        TextField achFourn = new TextField(); achFourn.setPromptText("Fournisseur (optionnel)");
        TextField achNote = new TextField(); achNote.setPromptText("Note (optionnel)");
        ToggleGroup achMode = new ToggleGroup();
        RadioButton achDepense = new RadioButton("Dépense seulement");
        RadioButton achStock = new RadioButton("Au stock :");
        achDepense.setToggleGroup(achMode); achStock.setToggleGroup(achMode);
        achDepense.setSelected(true);
        for (RadioButton rb : Arrays.asList(achDepense, achStock))
            rb.setStyle("-fx-text-fill: white; -fx-font-size: 15px;");
        ComboBox<String> achIng = new ComboBox<>();
        achIng.setDisable(true);
        Button achSave = new Button("Ajouter l'achat");
        achSave.getStyleClass().add("btn-primary");
        achSave.setStyle("-fx-font-size: 17px; -fx-font-weight: bold;");
        Button achNouveau = new Button("Nouveau / annuler la modification");
        Label achNotice = new Label(isAdmin
                ? "Achat lié au stock : quantité et coût moyen mis à jour. "
                  + "Dépense seulement : aucun stock fictif."
                : "Lecture seule : les achats sont réservés à l'administrateur.");
        achNotice.getStyleClass().add("label"); achNotice.setWrapText(true);
        final Integer[] editingAchat = {null};
        Label achTotalJour = new Label();
        achTotalJour.setStyle("-fx-text-fill: white; -fx-font-size: 22px; -fx-font-weight: bold;");
        Label achBilanJour = new Label();
        achBilanJour.setWrapText(true);
        java.util.function.Supplier<TableView<Db.Achat>> fabriqueTableAchats = () -> {
            TableView<Db.Achat> t = new TableView<>();
            t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
            t.getColumns().addAll(
                colS("Date / heure", a -> a.dateHeure.substring(8, 10) + "/" + a.dateHeure.substring(5, 7) + " " + a.dateHeure.substring(11, 16)),
                colS("Article", a -> a.article),
                colS("Catégorie", a -> a.categorie),
                colS("Quantité", a -> fmt(a.quantite) + " " + a.unite),
                colS("Prix unit.", a -> fmt(a.prixUnitaire) + " DA"),
                colS("Total", a -> fmt(a.coutTotal) + " DA"),
                colS("Fournisseur", a -> a.fournisseur == null ? "" : a.fournisseur),
                colS("Stock", a -> a.stockLie() ? "Oui" : "Dépense"));
            return t;
        };
        TableView<Db.Achat> achTableJour = fabriqueTableAchats.get();
        achTableJour.setPlaceholder(new Label(
                "Aucun achat aujourd'hui — ajoutez votre premier achat."));
        Button achModifierJour = new Button("Modifier la sélection");
        Button achSupprimerJour = new Button("Supprimer la sélection");
        // Historique : filtres + totaux
        DatePicker histDebut = new DatePicker(LocalDate.now().withDayOfMonth(1));
        DatePicker histFin = new DatePicker(LocalDate.now());
        histDebut.setConverter(formatDateFr); histFin.setConverter(formatDateFr);
        TextField histRecherche = new TextField();
        histRecherche.setPromptText("Rechercher article / fournisseur…");
        Button histAppliquer = new Button("Appliquer");
        Label histTotaux = new Label();
        histTotaux.setStyle("-fx-text-fill: white; -fx-font-size: 17px; -fx-font-weight: bold;");
        histTotaux.setWrapText(true);
        TableView<Db.Achat> achTableHist = fabriqueTableAchats.get();
        achTableHist.setPlaceholder(new Label("Aucun achat sur cette période."));
        Button achModifierHist = new Button("Modifier la sélection");
        Button achSupprimerHist = new Button("Supprimer la sélection");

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
                LocalDate auj = LocalDate.now();
                List<Db.Achat> achatsJour = db.achats(auj, auj, null);
                achTableJour.setItems(FXCollections.observableArrayList(achatsJour));
                achTotalJour.setText("Total des achats du jour : "
                        + fmt(db.totalAchats(auj, auj, null)) + " DA"
                        + "  (" + achatsJour.size() + " achat" + (achatsJour.size() > 1 ? "s" : "") + ")");
                Db.Bilan bilanJour = db.bilan(auj, auj);
                achBilanJour.setText("Ventes du jour : " + fmt(bilanJour.ventes) + " DA"
                        + "   −   Achats du jour : " + fmt(bilanJour.achats) + " DA"
                        + "   =   Différence : " + fmtSigne(bilanJour.difference())
                        + "   (Ventes − Achats, pas un bénéfice net)");
                achBilanJour.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: "
                        + (bilanJour.difference() >= 0 ? "#7be495;" : "#ff9d9d;"));
                LocalDate hd = histDebut.getValue() == null ? auj.withDayOfMonth(1) : histDebut.getValue();
                LocalDate hf = histFin.getValue() == null ? auj : histFin.getValue();
                if (hf.isBefore(hd)) { LocalDate tmp = hd; hd = hf; hf = tmp; }
                List<Db.Achat> achatsHist = db.achats(hd, hf, histRecherche.getText());
                achTableHist.setItems(FXCollections.observableArrayList(achatsHist));
                Db.Bilan bilanPeriode = db.bilan(hd, hf);
                Db.Bilan bilanSemaine = db.bilan(auj.minusDays(6), auj);
                Db.Bilan bilanMois = db.bilan(auj.withDayOfMonth(1), auj);
                histTotaux.setText("Achats période : " + fmt(db.totalAchats(hd, hf, histRecherche.getText()))
                        + " DA (" + achatsHist.size() + " achats)"
                        + "\nVentes − Achats période : " + fmt(bilanPeriode.ventes) + " − "
                        + fmt(bilanPeriode.achats) + " = " + fmtSigne(bilanPeriode.difference())
                        + "\nAujourd'hui : ventes " + fmt(bilanJour.ventes) + " − achats "
                        + fmt(bilanJour.achats) + " = " + fmtSigne(bilanJour.difference())
                        + "    •    7 derniers jours : " + fmt(bilanSemaine.ventes) + " − "
                        + fmt(bilanSemaine.achats) + " = " + fmtSigne(bilanSemaine.difference())
                        + "    •    Mois en cours : " + fmt(bilanMois.ventes) + " − "
                        + fmt(bilanMois.achats) + " = " + fmtSigne(bilanMois.difference()));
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
        // ---- Achats quotidiens : formulaire, edition, suppression ----
        final Tab[] ongletAchats = new Tab[1];
        Runnable majTotalAchat = () -> {
            try {
                double q = parseDouble(achQte.getText());
                double p = parseDouble(achPrix.getText());
                achTotal.setText("Total : " + fmt(q * p) + " DA");
            } catch (Exception ex) { achTotal.setText("Total : — DA"); }
        };
        achQte.textProperty().addListener((o, a, b) -> majTotalAchat.run());
        achPrix.textProperty().addListener((o, a, b) -> majTotalAchat.run());
        Runnable majModeAchat = () -> {
            boolean lie = achStock.isSelected();
            achIng.setDisable(!lie || !isAdmin);
            achArticle.setDisable(lie || !isAdmin);
            achUnite.setDisable(lie || !isAdmin);
            if (lie) {
                achCategorie.setValue("Ingrédients");
                try {
                    Integer id = ingParNom.get(achIng.getValue());
                    Db.Ingredient i = id == null ? null : db.ingredient(id);
                    if (i != null) { achArticle.setText(i.nom); achUnite.setValue(i.unite); }
                } catch (Exception ex) { error(ex); }
            }
        };
        achMode.selectedToggleProperty().addListener((o, a, b) -> majModeAchat.run());
        achIng.setOnAction(e -> { if (achStock.isSelected()) majModeAchat.run(); });
        Runnable resetAchat = () -> {
            editingAchat[0] = null;
            achDate.setValue(LocalDate.now());
            achArticle.clear(); achQte.clear(); achPrix.clear();
            achFourn.clear(); achNote.clear();
            achCategorie.setValue("Autre"); achUnite.setValue("pièce");
            achDepense.setSelected(true);
            achSave.setText("Ajouter l'achat");
            majTotalAchat.run(); majModeAchat.run();
        };
        achNouveau.setOnAction(e -> resetAchat.run());
        achSave.setOnAction(e -> {
            try {
                if (!isAdmin) { info("Réservé à l'administrateur."); return; }
                if (achDate.getValue() == null) { info("Choisissez la date de l'achat."); return; }
                double qte, prix;
                try {
                    qte = parseDouble(achQte.getText());
                    prix = parseDouble(achPrix.getText());
                } catch (NumberFormatException ex) {
                    info("Quantité et prix unitaire doivent être des nombres (ex : 2,5 et 500).");
                    return;
                }
                if (qte <= 0) { info("La quantité doit être supérieure à 0."); return; }
                if (prix <= 0) { info("Le prix unitaire doit être supérieur à 0 DA."); return; }
                Integer ingId = null;
                if (achStock.isSelected()) {
                    ingId = ingParNom.get(achIng.getValue());
                    if (ingId == null) { info("Choisissez l'ingrédient de stock."); return; }
                } else if (achArticle.getText().trim().isEmpty()) {
                    info("Nom de l'article requis."); return;
                }
                String unite = achUnite.getValue() == null ? "pièce" : achUnite.getValue();
                if (editingAchat[0] == null) {
                    db.ajouterAchat(achDate.getValue(), achArticle.getText(),
                            achCategorie.getValue(), qte, unite, prix,
                            achFourn.getText(), achNote.getText(), ingId, currentUser);
                    info("Achat ajouté : " + fmt(qte * prix) + " DA"
                            + (ingId != null ? " — stock et coût moyen mis à jour."
                                              : " — dépense seulement."));
                } else {
                    db.modifierAchat(editingAchat[0], achDate.getValue(), achArticle.getText(),
                            achCategorie.getValue(), qte, unite, prix,
                            achFourn.getText(), achNote.getText(), ingId, currentUser);
                    info("Achat modifié : " + fmt(qte * prix) + " DA.");
                }
                resetAchat.run(); reload.run();
            } catch (Exception ex) { error(ex); }
        });
        java.util.function.Consumer<Db.Achat> chargerAchat = a -> {
            if (a == null) { info("Sélectionnez un achat dans la liste."); return; }
            if (!isAdmin) { info("Lecture seule : modification réservée à l'administrateur."); return; }
            editingAchat[0] = a.id;
            achDate.setValue(a.date());
            achCategorie.setValue(a.categorie);
            achQte.setText(fmt(a.quantite)); achPrix.setText(fmt(a.prixUnitaire));
            achFourn.setText(a.fournisseur == null ? "" : a.fournisseur);
            achNote.setText(a.note == null ? "" : a.note);
            if (a.stockLie()) {
                achStock.setSelected(true);
                try {
                    Db.Ingredient i = db.ingredient(a.ingredientId);
                    if (i != null) achIng.setValue(i.nom);
                } catch (Exception ex) { error(ex); }
            } else {
                achDepense.setSelected(true);
                achArticle.setText(a.article); achUnite.setValue(a.unite);
            }
            achSave.setText("Enregistrer la modification");
            majModeAchat.run(); majTotalAchat.run();
            if (ongletAchats[0] != null && ongletAchats[0].getTabPane() != null)
                ongletAchats[0].getTabPane().getSelectionModel().select(ongletAchats[0]);
        };
        java.util.function.Consumer<Db.Achat> supprimerAchat = a -> {
            if (a == null) { info("Sélectionnez un achat dans la liste."); return; }
            if (!isAdmin) { info("Lecture seule : suppression réservée à l'administrateur."); return; }
            Alert conf = styleAlert(new Alert(Alert.AlertType.CONFIRMATION,
                    "Supprimer l'achat « " + a.article + " » (" + fmt(a.coutTotal) + " DA)"
                    + (a.stockLie() ? " ? Le stock sera retiré d'autant." : " ?"),
                    ButtonType.YES, ButtonType.NO));
            conf.setTitle("Supprimer l'achat"); conf.setHeaderText(null);
            if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
            try {
                db.supprimerAchat(a.id, currentUser);
                if (editingAchat[0] != null && editingAchat[0] == a.id) resetAchat.run();
                reload.run();
                info("Achat supprimé.");
            } catch (Exception ex) { error(ex); }
        };
        achModifierJour.setOnAction(e -> chargerAchat.accept(
                achTableJour.getSelectionModel().getSelectedItem()));
        achSupprimerJour.setOnAction(e -> supprimerAchat.accept(
                achTableJour.getSelectionModel().getSelectedItem()));
        achModifierHist.setOnAction(e -> chargerAchat.accept(
                achTableHist.getSelectionModel().getSelectedItem()));
        achSupprimerHist.setOnAction(e -> supprimerAchat.accept(
                achTableHist.getSelectionModel().getSelectedItem()));
        for (TableView<Db.Achat> t : Arrays.asList(achTableJour, achTableHist))
            t.setRowFactory(tv -> {
                TableRow<Db.Achat> row = new TableRow<>();
                row.setOnMouseClicked(ev -> {
                    if (ev.getClickCount() == 2 && !row.isEmpty()) chargerAchat.accept(row.getItem());
                });
                return row;
            });
        histAppliquer.setOnAction(e -> reload.run());
        histRecherche.setOnAction(e -> reload.run());
        // Vendeur (PIN actif) : achats en lecture seule, comme Produits.
        if (!isAdmin) {
            for (javafx.scene.Node n : Arrays.asList(achDate, achArticle, achCategorie,
                    achQte, achUnite, achPrix, achFourn, achNote, achDepense, achStock,
                    achIng, achSave, achNouveau, achModifierJour, achSupprimerJour,
                    achModifierHist, achSupprimerHist))
                n.setDisable(true);
        }
        majModeAchat.run();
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
        mvtForm.getChildren().addAll(mfh, label("Ingrédient"), mvtIng, label("Type"), mvtType,
                label("Quantité"), mvtQte, label("Motif"), mvtMotif, mvtBtn);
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

        // Achats du jour : formulaire rapide a gauche, liste + total a droite
        VBox achForm = new VBox(7);
        achForm.getStyleClass().add("panel"); achForm.setPrefWidth(340);
        Label afh = new Label("Nouvel achat"); afh.getStyleClass().add("h");
        achNotice.setText(isAdmin
                ? "Au stock : quantité + coût moyen à jour. Dépense : aucun stock fictif."
                : "Lecture seule : réservé à l'administrateur.");
        java.util.function.BiFunction<String, javafx.scene.Node, HBox> ligneForm = (texte, champ) -> {
            Label l = label(texte); l.setPrefWidth(104); l.setMinWidth(104); l.setWrapText(true);
            HBox ligne = new HBox(8, l, champ);
            ligne.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(champ, Priority.ALWAYS);
            return ligne;
        };
        for (javafx.scene.Node n : Arrays.asList(achDate, achArticle, achCategorie,
                achPrix, achFourn, achNote, achIng))
            ((Region) n).setMaxWidth(Double.MAX_VALUE);
        achQte.setPrefWidth(110);
        achUnite.setPrefWidth(104); achUnite.setMinWidth(104);
        HBox qteUnite = new HBox(8, achQte, achUnite);
        HBox.setHgrow(achQte, Priority.ALWAYS);
        HBox modeStock = new HBox(8, achStock, achIng);
        modeStock.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(achIng, Priority.ALWAYS);
        achSave.setMaxWidth(Double.MAX_VALUE);
        achNouveau.setMaxWidth(Double.MAX_VALUE);
        achForm.getChildren().addAll(afh, achNotice,
                ligneForm.apply("Date", achDate),
                ligneForm.apply("Article", achArticle),
                ligneForm.apply("Catégorie", achCategorie),
                ligneForm.apply("Quantité", qteUnite),
                ligneForm.apply("Prix unit. (DA)", achPrix), achTotal,
                ligneForm.apply("Fournisseur", achFourn),
                ligneForm.apply("Note", achNote),
                achDepense, modeStock, achSave, achNouveau);
        ScrollPane achFormScroll = new ScrollPane(achForm);
        achFormScroll.setFitToWidth(true);
        achFormScroll.setPrefWidth(368);
        achFormScroll.setMinWidth(368);
        achFormScroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox achJourDroite = new VBox(10, achTotalJour, achBilanJour, achTableJour,
                new HBox(10, achModifierJour, achSupprimerJour));
        VBox.setVgrow(achTableJour, Priority.ALWAYS);
        HBox achJourTab = new HBox(16, achFormScroll, achJourDroite);
        HBox.setHgrow(achJourDroite, Priority.ALWAYS);
        achJourTab.setPadding(new Insets(12, 0, 0, 0));
        // Historique des achats
        HBox histFiltres = new HBox(10, label("Du"), histDebut, label("au"), histFin,
                histRecherche, histAppliquer);
        histFiltres.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(histRecherche, Priority.ALWAYS);
        VBox histTab = new VBox(10, histFiltres, histTotaux, achTableHist,
                new HBox(10, achModifierHist, achSupprimerHist));
        VBox.setVgrow(achTableHist, Priority.ALWAYS);
        histTab.setPadding(new Insets(12, 0, 0, 0));

        Tab ongletStock = new Tab("Stock", ingTab);
        Tab ongletAchatsJour = new Tab("Achats du jour", achJourTab);
        Tab ongletHistorique = new Tab("Historique", histTab);
        ongletAchats[0] = ongletAchatsJour;
        TabPane tabs = new TabPane(ongletStock, ongletAchatsJour, ongletHistorique,
                new Tab("Mouvements", mvtTab),
                new Tab("Recettes", recTab));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        // Capture de test : CAISSE_STOCK_TAB=achats|historique
        String stockTab = System.getenv("CAISSE_STOCK_TAB");
        if ("achats".equals(stockTab)) tabs.getSelectionModel().select(ongletAchatsJour);
        else if ("historique".equals(stockTab)) tabs.getSelectionModel().select(ongletHistorique);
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
                        + fmt(r.couverturePct()) + " % du CA ; le reste n'a pas de recette/coût connu)"
                        + "\nAchats (dépenses) sur la période : " + fmt(r.achatsDepenses) + " DA"
                        + "  (" + r.achatsNombre + " achats — ligne séparée, non déduite une"
                        + " deuxième fois de la marge ci-dessus)"
                        + "\nVentes − Achats sur la période : " + fmt(r.ca) + " − "
                        + fmt(r.achatsDepenses) + " = " + fmtSigne(r.ca - r.achatsDepenses)
                        + "  (différence simple, pas un bénéfice net)");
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
        if (!isAdmin) {
            // PIN actif + vendeur : les reglages (dont PIN admin) sont
            // reserves a l'administrateur. PIN off = isAdmin, acces direct.
            VBox refuse = new VBox(12);
            refuse.getStyleClass().add("panel");
            Label rh = new Label("Réglages"); rh.getStyleClass().add("h");
            Label rm = new Label("Réservé à l'administrateur.");
            rm.getStyleClass().add("label"); rm.setWrapText(true);
            refuse.getChildren().addAll(rh, rm);
            VBox wrapRefuse = new VBox(refuse); wrapRefuse.setPadding(new Insets(20));
            return wrapRefuse;
        }
        VBox box = new VBox(14);
        box.getStyleClass().add("panel");
        Label h = new Label("Réglages"); h.getStyleClass().add("h");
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
        testPrint.setOnAction(e -> printTicketTest());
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
        // ---- Sauvegarde : automatique toujours active, sans config ----
        Label bh = new Label("Sauvegarde — vos données sont protégées");
        bh.getStyleClass().add("h");
        Label localLabel = new Label();
        localLabel.getStyleClass().add("label"); localLabel.setWrapText(true);
        Label dossierLabel = new Label();
        dossierLabel.getStyleClass().add("label"); dossierLabel.setWrapText(true);
        Label statutLabel = new Label();
        statutLabel.getStyleClass().add("label"); statutLabel.setWrapText(true);
        Runnable majBackupLabels = () -> {
            String derniereLocale = db.getSetting("derniere_sauvegarde_locale",
                    db.getSetting("derniere_sauvegarde", ""));
            localLabel.setText("Sauvegarde automatique TOUJOURS active "
                    + "(1×/jour + à la fermeture, 7 copies, base + photos) :\n"
                    + db.dossierSauvegardesLocales().getAbsolutePath()
                    + "\nDernière sauvegarde automatique : "
                    + (derniereLocale == null || derniereLocale.isEmpty()
                        ? "jamais — elle se fera à la fermeture, ou cliquez "
                          + "« Sauvegarder maintenant »" : derniereLocale));
            String dossier = db.getSetting("dossier_sauvegarde", "");
            boolean configure = dossier != null && !dossier.trim().isEmpty();
            boolean ok = configure && new File(dossier.trim()).isDirectory();
            dossierLabel.setText("Copie externe (2e disque / clé USB, optionnel) : "
                    + (!configure ? "non configurée — la sauvegarde locale ci-dessus "
                                    + "protège déjà vos données"
                       : dossier.trim())
                    + (configure && !ok
                        ? "\n⚠ Dossier externe introuvable : branchez le disque/la clé. "
                          + "La sauvegarde locale continue, la caisse n'est pas bloquée."
                        : "")
                    + (configure
                        ? "\nDernière copie externe : "
                          + db.getSetting("derniere_sauvegarde_externe", "jamais")
                        : ""));
            statutLabel.setText("Statut local : "
                    + db.getSetting("sauvegarde_statut", "—")
                    + "\nStatut externe : "
                    + db.getSetting("sauvegarde_externe_statut", "—"));
        };
        Button choisirDossier = new Button("Choisir le dossier externe (USB)…");
        choisirDossier.setOnAction(e -> {
            DirectoryChooser dc = new DirectoryChooser();
            dc.setTitle("Dossier de copie externe (2e disque / clé USB)");
            File f = dc.showDialog(stage);
            if (f == null) return;
            try {
                db.setSetting("dossier_sauvegarde", f.getAbsolutePath());
                majBackupLabels.run();
                info("Copie externe configurée : " + f.getAbsolutePath()
                        + "\nElle se fera en plus de la sauvegarde locale automatique.");
            } catch (Exception ex) { error(ex); }
        });
        Button sauvegarder = new Button("Sauvegarder maintenant");
        sauvegarder.getStyleClass().add("btn-primary");
        sauvegarder.setOnAction(e -> {
            try {
                Db.ResultatSauvegarde r = db.sauvegarderMaintenant();
                majBackupLabels.run();
                info("Sauvegarde créée : " + r.locale.getAbsolutePath()
                        + (r.externe != null && !r.externe.equals(r.locale)
                            ? "\nCopie externe : " + r.externe.getAbsolutePath() : "")
                        + (r.avertissement != null ? "\n⚠ " + r.avertissement : ""));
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
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                    "Sauvegardes caisse (base + photos)", "*.zip", "*.db"));
            String dossier = db.getSetting("dossier_sauvegarde", "");
            if (dossier != null && new File(dossier.trim()).isDirectory())
                fc.setInitialDirectory(new File(dossier.trim()));
            else if (db.dossierSauvegardesLocales().isDirectory())
                fc.setInitialDirectory(db.dossierSauvegardesLocales());
            File f = fc.showOpenDialog(stage);
            if (f == null) return;
            Alert a = styleAlert(new Alert(Alert.AlertType.CONFIRMATION,
                    "Restaurer " + f.getName() + " ? Les données actuelles seront remplacées "
                    + "(base + photos). Une copie de sécurité complète de l'état actuel "
                    + "sera conservée dans le dossier des sauvegardes locales.",
                    ButtonType.YES, ButtonType.NO));
            a.setHeaderText(null);
            if (a.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
            try {
                File securite = db.restaurer(f);
                applyTheme(); updateUserLabel(); updateStockBadge(); majBackupLabels.run();
                info("Restauration terminée (base + photos). Copie de sécurité "
                        + "de l'ancien état : " + securite.getAbsolutePath());
            } catch (Exception ex) { error(ex); }
        });
        majBackupLabels.run();
        box.getChildren().addAll(h, pin, tactile, impression,
                label("Largeur du rouleau papier (mm)"), rouleau, testPrint,
                new Separator(), label("Fond de caisse du matin (DA)"), fondField, setFond,
                new Separator(), label("Code PIN administrateur"), pinField, setPin,
                new Separator(), bh, localLabel, dossierLabel, choisirDossier,
                new HBox(10, sauvegarder, restaurer), statutLabel,
                new Separator(), data);
        VBox wrap = new VBox(box); wrap.setPadding(new Insets(20));
        ScrollPane scroll = new ScrollPane(wrap); scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox outer = new VBox(scroll); VBox.setVgrow(scroll, Priority.ALWAYS);
        if ("1".equals(System.getenv("CAISSE_SCROLL_BACKUP")))
            Platform.runLater(() -> scroll.setVvalue(1.0)); // capture de test
        return outer;
    }
    private void saveBool(String cle, boolean v) {
        try { db.setSetting(cle, v ? "1" : "0"); updateUserLabel(); }
        catch (Exception e) { error(e); }
    }
    /** Applique le theme unique Verre iOS ; normalise toute ancienne valeur
     *  stockee (anciens themes supprimes) vers "verre-ios". */
    private void applyTheme() {
        try {
            if (!THEME.equals(db.getSetting("theme", THEME)))
                db.setSetting("theme", THEME);
        } catch (Exception ignored) { }
        java.net.URL css = getClass().getResource("/theme-" + THEME + ".css");
        scene.getStylesheets().clear();
        if (css != null) scene.getStylesheets().add(css.toExternalForm());
    }

    // ---------------- Cloture de journee (Z) ----------------
    private String texteZ(Db.Cloture c) {
        return "SHAWARMA +213 — CLÔTURE DE JOURNÉE (Z)\n"
            + "Date : " + c.date + (c.dateHeure == null ? "" : "  •  clôturée le " + c.dateHeure) + "\n"
            + "Tickets valides : " + c.tickets + "\n"
            + "Chiffre d'affaires (net) : " + c.ca + " DA\n"
            + "Remises accordées : −" + c.remises + " DA (déjà déduites du CA)\n"
            + "Annulations : " + c.annulations + "\n"
            + "Achats du jour (dépenses) : " + c.achats + " DA"
            + " (informatif, non déduit des espèces attendues)\n"
            + "Fond de caisse du matin : " + c.fond + " DA\n"
            + "ESPÈCES ATTENDUES DANS LE TIROIR : " + c.especesAttendues + " DA";
    }
    private void printZ(Db.Cloture c) {
        if (db.getBool("impression_active"))
            info(texteZ(c) + "\n\n(Impression XP-470B : branchement finalisé avec le papier, "
                    + "rouleau " + db.getSetting("largeur_rouleau", "80") + " mm.)");
        else info(texteZ(c) + "\n\nImpression désactivée : activez-la dans Réglages pour réimprimer le Z.");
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
        Image logo = loadImage("caisse-icon.png"); // icone iOS 3D, coins transparents
        if (logo != null) {
            ImageView iv = new ImageView(logo);
            iv.setFitWidth(190); iv.setFitHeight(190); iv.setPreserveRatio(true);
            iv.setSmooth(true);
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
                () -> { showScreen("vente"); currentCategory = 0; selectedTile = 0; refreshGrid(); focusSelectedTileLater(); });
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.DIGIT2, KeyCombination.CONTROL_DOWN),
                () -> { showScreen("vente"); currentCategory = 1; selectedTile = 0; refreshGrid(); focusSelectedTileLater(); });
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.DIGIT3, KeyCombination.CONTROL_DOWN),
                () -> { showScreen("vente"); currentCategory = 2; selectedTile = 0; refreshGrid(); focusSelectedTileLater(); });
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.DIGIT4, KeyCombination.CONTROL_DOWN),
                () -> { showScreen("vente"); currentCategory = 3; selectedTile = 0; refreshGrid(); focusSelectedTileLater(); });
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.DIGIT5, KeyCombination.CONTROL_DOWN),
                () -> { showScreen("vente"); currentCategory = 4; selectedTile = 0; refreshGrid(); focusSelectedTileLater(); });
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.F, KeyCombination.CONTROL_DOWN),
                // runLater : apres le focus-tuile de showScreen, la recherche garde le focus.
                () -> { showScreen("vente"); Platform.runLater(() -> {
                    searchField.requestFocus(); searchField.selectAll(); }); });
        // Filtre (phase capture) : Tab / fleches / Espace sur la vente, avant les
        // controles, pour que les champs de saisie ne les avalent pas. Les dialogues
        // et la calculatrice sont dans d'autres scenes : non concernes.
        scene.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (!"vente".equals(currentScreen)) return;
            Node focus0 = scene.getFocusOwner();
            boolean typing0 = focus0 instanceof TextInputControl || focus0 instanceof ComboBox
                    || focus0 instanceof DatePicker;
            // Ctrl+Z : annuler le dernier ajout (hors champ de saisie, ou il garde
            // son role d'annulation de texte).
            if (e.isControlDown() && !e.isAltDown() && !e.isMetaDown()
                    && e.getCode() == KeyCode.Z) {
                if (!typing0) { undoLastAdd(); e.consume(); }
                return;
            }
            if (e.isControlDown() || e.isAltDown() || e.isMetaDown()) return;
            // Echap pendant une recherche : effacer la recherche et revenir aux
            // tuiles, sans annuler le ticket (prioritaire seulement si recherche active).
            if (e.getCode() == KeyCode.ESCAPE && searchField.getText() != null
                    && !searchField.getText().isEmpty()) {
                searchField.clear(); refreshGrid(); focusSelectedTileLater(); e.consume(); return;
            }
            // Page suivante / precedente : categorie suivante / precedente, en boucle.
            if (e.getCode() == KeyCode.PAGE_DOWN || e.getCode() == KeyCode.PAGE_UP) {
                int n = Db.CATEGORIES.length;
                currentCategory = ((currentCategory
                        + (e.getCode() == KeyCode.PAGE_DOWN ? 1 : -1)) % n + n) % n;
                selectedTile = 0; refreshGrid(); focusSelectedTileLater(); e.consume(); return;
            }
            if (tileNodes.isEmpty()) return;
            if (e.getCode() == KeyCode.TAB) {
                moveSelectionTab(e.isShiftDown()); e.consume(); return;
            }
            Node focus = scene.getFocusOwner();
            // Dans un champ de saisie, fleches et Espace gardent leur role normal
            // (curseur / espace) ; Tab ci-dessus est la sortie vers les tuiles.
            if (focus instanceof TextInputControl || focus instanceof ComboBox
                    || focus instanceof DatePicker) return;
            switch (e.getCode()) {
                case LEFT: case RIGHT: case UP: case DOWN:
                    moveSelectionArrow(e.getCode()); e.consume(); break;
                case SPACE:
                    changeSelectedQty(1); e.consume(); break;
                default: break;
            }
        });
        // Taper une lettre hors champ de saisie : demarrer la recherche avec elle.
        scene.addEventFilter(KeyEvent.KEY_TYPED, e -> {
            if (!"vente".equals(currentScreen)) return;
            if (e.isControlDown() || e.isAltDown() || e.isMetaDown()) return;
            String ch = e.getCharacter();
            if (ch == null || ch.length() != 1 || !Character.isLetter(ch.charAt(0))) return;
            Node focus = scene.getFocusOwner();
            if (focus instanceof TextInputControl || focus instanceof ComboBox
                    || focus instanceof DatePicker) return;
            searchField.setText(ch);
            searchField.requestFocus();
            searchField.positionCaret(1);
            e.consume();
        });
        scene.setOnKeyPressed(e -> {
            // Touches de fonction : navigation sans souris, partout.
            switch (e.getCode()) {
                case F1: showScreen("vente"); e.consume(); return;
                case F2: showScreen("journal"); e.consume(); return;
                case F3: showScreen("produits"); e.consume(); return;
                case F4: showScreen("stock"); e.consume(); return;
                case F5: showScreen("rapport"); e.consume(); return;
                case F6:
                    if ("vente".equals(currentScreen) && recuField != null) {
                        recuField.requestFocus(); recuField.selectAll();
                    }
                    e.consume(); return;
                case F7:
                    if ("vente".equals(currentScreen)) showRemiseDialog();
                    e.consume(); return;
                case F8:
                    if ("vente".equals(currentScreen)) {
                        if (!ticket.isEmpty()) mettreTicketEnAttente();
                        else showAttenteDialog();
                    }
                    e.consume(); return;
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
                case LEFT: case RIGHT: case UP: case DOWN:
                    moveSelectionArrow(e.getCode()); e.consume(); break;
                case ADD: case PLUS: case EQUALS:
                    changeSelectedQty(1); e.consume(); break;
                case SUBTRACT: case MINUS:
                    changeSelectedQty(-1); e.consume(); break;
                case ENTER: validateSale(); e.consume(); break;
                default: break;
            }
        });
    }

    // Police par defaut facon iPhone : SF Pro d'Apple n'est pas redistribuable,
    // on embarque Inter (SIL OFL 1.1, licence dans /fonts/LICENSE-Inter.txt),
    // tres proche de SF Pro, sous-ensemble latin leger (~60 Ko par graisse).
    // Chargee avant la premiere scene ; le CSS .root la met en premier choix
    // partout (vente, ticket, tableaux, dialogues, PIN, calculatrice...).
    private void loadFonts() {
        for (String w : new String[]{"Regular", "SemiBold", "Bold"}) {
            try (InputStream in = getClass().getResourceAsStream("/fonts/Inter-" + w + ".ttf")) {
                if (in != null) {
                    Font f = Font.loadFont(in, 14);
                    if (f != null && System.getenv("CAISSE_DEBUG_FONT") != null)
                        System.out.println("FONT " + w + " -> family=" + f.getFamily()
                                + " name=" + f.getName());
                }
            } catch (Exception ignored) { /* repli CSS : Segoe UI / sans-serif */ }
        }
    }
    // Les Alert JavaFX n'heritent pas du CSS de la scene : on le leur donne
    // pour qu'elles utilisent aussi la police par defaut (Inter) + le verre iOS.
    private Alert styleAlert(Alert a) {
        if (scene != null) a.getDialogPane().getStylesheets().addAll(scene.getStylesheets());
        if (stage != null) a.initOwner(stage);
        return a;
    }
    private void info(String msg) {
        Alert a = styleAlert(new Alert(Alert.AlertType.INFORMATION, msg, ButtonType.OK));
        a.setHeaderText(null); a.showAndWait();
    }
    private void error(Exception e) {
        e.printStackTrace();
        Alert a = styleAlert(new Alert(Alert.AlertType.ERROR, String.valueOf(e.getMessage()), ButtonType.OK));
        a.setHeaderText("Erreur"); a.showAndWait();
    }
}
