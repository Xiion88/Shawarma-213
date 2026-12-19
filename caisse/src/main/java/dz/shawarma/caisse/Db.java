package dz.shawarma.caisse;

import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Base SQLite locale : produits, ventes, reglages, utilisateurs. 100 % hors ligne. */
public final class Db {
    // 5 pages de vente. La 5e, Pack & Promotion (index 4, 2026-12-19),
    // demarre VIDE : l'admin y ajoute un pack hebdomadaire / une promotion
    // quand il veut. Un pack = UN produit a UN prix fixe, composition libre
    // en texte (sandwich + plat + toumia + boisson...) : la regle
    // "chaque article son prix" ne s'applique pas a l'interieur du pack.
    public static final String[] CATEGORIES = {
        "Sandwichs & Tacos", "Poutines", "Box & Plats", "Suppléments & Boissons",
        "Pack & Promotion"
    };
    private Connection conn;
    public final File dataDir;

    public static File defaultDataDir() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            String pd = System.getenv("ProgramData");
            if (pd == null || pd.isEmpty()) pd = "C:\\ProgramData";
            return new File(pd, "Shawarma213\\Caisse");
        }
        return new File(System.getProperty("user.home"), ".shawarma213-caisse");
    }

    public Db() throws Exception { this(defaultDataDir()); }

    public Db(File dir) throws Exception {
        this.dataDir = dir;
        if (!dir.exists()) dir.mkdirs();
        // Defense SQLITE_READONLY : si la base a ete creee par un lancement
        // eleve (page de fin de l'installeur), retirer l'attribut lecture
        // seule quand c'est possible. Best-effort : sans effet si les ACL
        // Windows refusent (l'installeur 2.2 accorde Modify aux Utilisateurs).
        try {
            dir.setWritable(true);
            for (String n : new String[]{"caisse.db", "caisse.db-wal", "caisse.db-shm"}) {
                File f = new File(dir, n);
                if (!f.exists()) continue;
                if (!f.canWrite()) f.setWritable(true);
                try {
                    java.nio.file.attribute.DosFileAttributeView dos = Files.getFileAttributeView(
                            f.toPath(), java.nio.file.attribute.DosFileAttributeView.class);
                    if (dos != null && dos.readAttributes().isReadOnly()) dos.setReadOnly(false);
                } catch (Exception ignored2) { }
            }
        } catch (Exception ignored) { }
        Class.forName("org.sqlite.JDBC");
        conn = DriverManager.getConnection("jdbc:sqlite:" + new File(dir, "caisse.db").getAbsolutePath());
        initSchema();
    }

    /** Schema + migrations + seeds. Rejoue aussi apres restauration d'une
     *  ancienne sauvegarde, pour qu'elle s'ouvre sans perte. */
    private void initSchema() throws Exception {
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA journal_mode=WAL");
            st.execute("PRAGMA foreign_keys=ON");
            st.execute("CREATE TABLE IF NOT EXISTS produits(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "nom TEXT NOT NULL, prix INTEGER NOT NULL, categorie INTEGER NOT NULL," +
                "image TEXT, actif INTEGER NOT NULL DEFAULT 1, ordre INTEGER NOT NULL DEFAULT 0," +
                "composition TEXT NOT NULL DEFAULT '')");
            st.execute("CREATE TABLE IF NOT EXISTS ventes(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "date_heure TEXT NOT NULL, vendeur TEXT NOT NULL, total INTEGER NOT NULL," +
                "recu INTEGER NOT NULL, monnaie INTEGER NOT NULL, annulee INTEGER NOT NULL DEFAULT 0)");
            st.execute("CREATE TABLE IF NOT EXISTS lignes_vente(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "vente_id INTEGER NOT NULL REFERENCES ventes(id), produit TEXT NOT NULL," +
                "prix INTEGER NOT NULL, quantite INTEGER NOT NULL)");
            st.execute("CREATE TABLE IF NOT EXISTS reglages(cle TEXT PRIMARY KEY, valeur TEXT)");
            st.execute("CREATE TABLE IF NOT EXISTS utilisateurs(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "nom TEXT NOT NULL, role TEXT NOT NULL, pin_hash TEXT, sel TEXT)");
            st.execute("CREATE TABLE IF NOT EXISTS ingredients(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "nom TEXT NOT NULL UNIQUE, unite TEXT NOT NULL DEFAULT 'kg'," +
                "quantite REAL NOT NULL DEFAULT 0, seuil REAL NOT NULL DEFAULT 0," +
                "cout_unitaire REAL NOT NULL DEFAULT 0)");
            st.execute("CREATE TABLE IF NOT EXISTS mouvements_stock(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "date_heure TEXT NOT NULL, ingredient_id INTEGER NOT NULL REFERENCES ingredients(id)," +
                "type TEXT NOT NULL, quantite REAL NOT NULL, motif TEXT, utilisateur TEXT)");
            // Achats quotidiens (2026-12-19) : article libre (depense seule,
            // ingredient_id NULL) OU lie a un ingredient de stock. Ancienne
            // table (ingredient obligatoire) migree par migrerAchats().
            st.execute("CREATE TABLE IF NOT EXISTS achats(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "date_heure TEXT NOT NULL, fournisseur TEXT, ingredient_id INTEGER REFERENCES ingredients(id)," +
                "quantite REAL NOT NULL, cout_total REAL NOT NULL," +
                "article TEXT NOT NULL DEFAULT '', categorie TEXT NOT NULL DEFAULT 'Ingrédients'," +
                "unite TEXT NOT NULL DEFAULT 'pièce', prix_unitaire REAL NOT NULL DEFAULT 0," +
                "note TEXT, utilisateur TEXT)");
            st.execute("CREATE TABLE IF NOT EXISTS recettes(produit_id INTEGER NOT NULL REFERENCES produits(id)," +
                "ingredient_id INTEGER NOT NULL REFERENCES ingredients(id), quantite REAL NOT NULL," +
                "PRIMARY KEY(produit_id, ingredient_id))");
            // Migration phase 2 : produit_id sur les lignes de vente (recettes / marge)
            boolean hasProduitId = false;
            try (ResultSet rs = st.executeQuery("PRAGMA table_info(lignes_vente)")) {
                while (rs.next()) if ("produit_id".equals(rs.getString("name"))) hasProduitId = true;
            }
            if (!hasProduitId) st.execute("ALTER TABLE lignes_vente ADD COLUMN produit_id INTEGER");
            // Migration 2026-12-19 : remise, tickets en attente, clotures (sans perte)
            boolean hasRemise = false, hasRemiseDetail = false;
            try (ResultSet rs = st.executeQuery("PRAGMA table_info(ventes)")) {
                while (rs.next()) {
                    if ("remise".equals(rs.getString("name"))) hasRemise = true;
                    if ("remise_detail".equals(rs.getString("name"))) hasRemiseDetail = true;
                }
            }
            if (!hasRemise) st.execute("ALTER TABLE ventes ADD COLUMN remise INTEGER NOT NULL DEFAULT 0");
            if (!hasRemiseDetail) st.execute("ALTER TABLE ventes ADD COLUMN remise_detail TEXT");
            st.execute("CREATE TABLE IF NOT EXISTS clotures(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "date TEXT NOT NULL UNIQUE, date_heure TEXT NOT NULL, tickets INTEGER NOT NULL," +
                "ca INTEGER NOT NULL, annulations INTEGER NOT NULL, remises INTEGER NOT NULL," +
                "fond INTEGER NOT NULL, especes_attendues INTEGER NOT NULL, utilisateur TEXT)");
            st.execute("CREATE TABLE IF NOT EXISTS tickets_attente(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "date_heure TEXT NOT NULL, total INTEGER NOT NULL, remise INTEGER NOT NULL DEFAULT 0," +
                "remise_detail TEXT)");
            st.execute("CREATE TABLE IF NOT EXISTS lignes_attente(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "ticket_id INTEGER NOT NULL REFERENCES tickets_attente(id), produit TEXT NOT NULL," +
                "prix INTEGER NOT NULL, quantite INTEGER NOT NULL, produit_id INTEGER)");
            // Migration 2026-12-19 : composition libre (packs/promotions).
            // Texte descriptif seulement, prix toujours manuel. Les lignes de
            // vente/attente gardent une copie au moment de la vente.
            for (String table : new String[]{"produits", "lignes_vente", "lignes_attente"}) {
                boolean hasComposition = false;
                try (ResultSet rs = st.executeQuery("PRAGMA table_info(" + table + ")")) {
                    while (rs.next()) if ("composition".equals(rs.getString("name"))) hasComposition = true;
                }
                if (!hasComposition)
                    st.execute("ALTER TABLE " + table + " ADD COLUMN composition TEXT NOT NULL DEFAULT ''");
            }
            migrerAchats(st);
            // Cloture Z : total des achats du jour (informatif, hors especes
            // attendues : un achat peut etre paye hors tiroir).
            boolean hasAchatsCloture = false;
            try (ResultSet rs = st.executeQuery("PRAGMA table_info(clotures)")) {
                while (rs.next()) if ("achats".equals(rs.getString("name"))) hasAchatsCloture = true;
            }
            if (!hasAchatsCloture)
                st.execute("ALTER TABLE clotures ADD COLUMN achats INTEGER NOT NULL DEFAULT 0");
        }
        seedIfEmpty();
        migrerCategoriesV2();
        seedIngredients();
    }

    /** Migration achats quotidiens : ancienne table = ingredient
     *  obligatoire, sans article/categorie/unite/prix unitaire/note.
     *  Recree la table (ingredient_id nullable) en conservant chaque
     *  ancien achat : article/unite repris de l'ingredient, categorie
     *  Ingrédients, prix unitaire = cout total / quantite. */
    private void migrerAchats(Statement st) throws Exception {
        boolean ingredientNotNull = false, hasArticle = false;
        try (ResultSet rs = st.executeQuery("PRAGMA table_info(achats)")) {
            while (rs.next()) {
                if ("ingredient_id".equals(rs.getString("name")))
                    ingredientNotNull = rs.getInt("notnull") == 1;
                if ("article".equals(rs.getString("name"))) hasArticle = true;
            }
        }
        if (!ingredientNotNull && hasArticle) return;
        st.execute("PRAGMA foreign_keys=OFF");
        try {
            st.execute("DROP TABLE IF EXISTS achats_migration");
            st.execute("CREATE TABLE achats_migration(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "date_heure TEXT NOT NULL, fournisseur TEXT, ingredient_id INTEGER REFERENCES ingredients(id)," +
                "quantite REAL NOT NULL, cout_total REAL NOT NULL," +
                "article TEXT NOT NULL DEFAULT '', categorie TEXT NOT NULL DEFAULT 'Ingrédients'," +
                "unite TEXT NOT NULL DEFAULT 'pièce', prix_unitaire REAL NOT NULL DEFAULT 0," +
                "note TEXT, utilisateur TEXT)");
            if (hasArticle) {
                st.execute("INSERT INTO achats_migration(id,date_heure,fournisseur,ingredient_id,quantite," +
                    "cout_total,article,categorie,unite,prix_unitaire,note,utilisateur) " +
                    "SELECT id,date_heure,fournisseur,ingredient_id,quantite,cout_total,article,categorie," +
                    "unite,prix_unitaire,note,utilisateur FROM achats");
            } else {
                st.execute("INSERT INTO achats_migration(id,date_heure,fournisseur,ingredient_id,quantite," +
                    "cout_total,article,categorie,unite,prix_unitaire) " +
                    "SELECT a.id,a.date_heure,a.fournisseur,a.ingredient_id,a.quantite,a.cout_total," +
                    "COALESCE(i.nom,'Ingrédient'),'Ingrédients',COALESCE(i.unite,'pièce')," +
                    "CASE WHEN a.quantite>0 THEN a.cout_total/a.quantite ELSE 0 END " +
                    "FROM achats a LEFT JOIN ingredients i ON i.id=a.ingredient_id");
            }
            st.execute("DROP TABLE achats");
            st.execute("ALTER TABLE achats_migration RENAME TO achats");
        } finally {
            st.execute("PRAGMA foreign_keys=ON");
        }
    }

    private void seedIfEmpty() throws Exception {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM produits")) {
            if (rs.next() && rs.getInt(1) > 0) return;
        }
        // Menu officiel 21 articles (PROJET.md, confirme le 2026-12-18)
        Object[][] menu = {
            // categorie 0 : Sandwichs & Tacos
            {"Sandwich shawarma", 350, 0, "01-sandwich-shawarma.jpg"},
            {"Chicken Cheese", 400, 0, "06-chees-crispy-normal.jpg"},
            {"Sandwich shawarma double", 450, 0, "02-sandwich-shawarma-double.jpg"},
            {"Chicken Cheese Double", 550, 0, "07-chees-double.jpg"},
            {"Tacos shawarma", 550, 0, "04-tacos-shawarma.jpg"},
            {"Tacos M", 550, 0, "05-tacos-m.jpg"},
            {"Tacos crispy", 600, 0, "23-tacos-crispy.jpg"},
            {"Tacos mixte", 700, 0, "24-tacos-mixte.jpg"},
            // categorie 1 : Poutines (page propre, demande du 2026-12-19)
            {"Poutine crispy", 450, 1, "21-poutine-crispy.jpg"},
            {"Poutine shawarma", 550, 1, "22-poutine-shawarma.jpg"},
            // categorie 2 : Box & Plats
            {"Box Kentucky 4 pièces", 500, 2, "08-box-kentucky-4-pieces.jpg"},
            {"Plat shawarma Arabia", 600, 2, "11-plat-shawarma-arabia.jpg"},
            {"Plat mixte", 700, 2, "13-plat-mixte.jpg"},
            {"Box Kentucky 8 pièces", 900, 2, "09-box-kentucky-8-pieces.jpg"},
            {"Plat shawarma moyen (2 pers.)", 1000, 2, "12-plat-shawarma-moyenne.jpg"},
            {"Grand plat (4 pers.)", 1800, 2, "15-plat-grand.jpg"},
            // categorie 3 : Supplements & Boissons
            {"Supplément sauce toumia", 50, 3, "18-supplement-sauce-toumia.jpg"},
            {"Supplément salade", 100, 3, "16-supplement-salade.jpg"},
            {"Supplément frites", 150, 3, "17-supplement-frites.jpg"},
            {"Canettes", 100, 3, "19-les-canettes.jpg"},
            {"Boissons 1L", 150, 3, "20-boissons-1l.jpg"},
        };
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO produits(nom,prix,categorie,image,actif,ordre) VALUES(?,?,?,?,1,?)")) {
            for (int i = 0; i < menu.length; i++) {
                ps.setString(1, (String) menu[i][0]);
                ps.setInt(2, (Integer) menu[i][1]);
                ps.setInt(3, (Integer) menu[i][2]);
                ps.setString(4, (String) menu[i][3]);
                ps.setInt(5, i);
                ps.addBatch();
            }
            ps.executeBatch();
        }
        setSetting("theme", "verre-ios");
        setSetting("pin_actif", "0");
        setSetting("impression_active", "0");
        setSetting("largeur_rouleau", "80");
        setSetting("mode_tactile", "0");
        setSetting("categories_v2", "1"); // base fraiche : deja en categories actuelles (Pack vide)
        // Utilisateurs par defaut : 1 admin + 4 vendeurs (PIN a definir par l'admin)
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO utilisateurs(nom,role) VALUES(?,?)")) {
            String[][] users = {{"Admin","admin"},{"Vendeur 1","vendeur"},{"Vendeur 2","vendeur"},
                                {"Vendeur 3","vendeur"},{"Vendeur 4","vendeur"}};
            for (String[] u : users) { ps.setString(1, u[0]); ps.setString(2, u[1]); ps.addBatch(); }
            ps.executeBatch();
        }
    }

    /**
     * Migration 3 -> 4 categories (2026-12-19, Poutines en page propre).
     * Base existante (ancien schema, flag absent) : anciens supplements
     * cat 2 -> 3 ; anciens Box/Plats cat 1 (hors Poutines) -> 2 ;
     * Poutines restent cat 1. Une seule fois, flag categories_v2 pose.
     * Base fraiche : le seed pose le flag, aucune migration.
     */
    private void migrerCategoriesV2() throws Exception {
        if ("1".equals(getSetting("categories_v2", "0"))) return;
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("UPDATE produits SET categorie=3 WHERE categorie=2");
            st.executeUpdate("UPDATE produits SET categorie=2 WHERE categorie=1 " +
                             "AND nom NOT LIKE 'Poutine%'");
            // Poutines : deja en categorie 1, rien a changer.
        }
        setSetting("categories_v2", "1");
    }

    // ---------- Produits ----------
    public static final class Produit {
        public int id, prix, categorie, ordre; public String nom, image, composition; public boolean actif;
    }
    public List<Produit> produits(boolean actifsSeulement) throws Exception {
        List<Produit> out = new ArrayList<>();
        String sql = "SELECT * FROM produits" + (actifsSeulement ? " WHERE actif=1" : "") +
                     " ORDER BY categorie, ordre, nom";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                Produit p = new Produit();
                p.id = rs.getInt("id"); p.nom = rs.getString("nom"); p.prix = rs.getInt("prix");
                p.categorie = rs.getInt("categorie"); p.image = rs.getString("image");
                p.actif = rs.getInt("actif") == 1; p.ordre = rs.getInt("ordre");
                p.composition = rs.getString("composition");
                out.add(p);
            }
        }
        return out;
    }
    /** Un produit par id, ou null s'il n'existe plus. */
    public Produit produit(int id) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM produits WHERE id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                Produit p = new Produit();
                p.id = rs.getInt("id"); p.nom = rs.getString("nom"); p.prix = rs.getInt("prix");
                p.categorie = rs.getInt("categorie"); p.image = rs.getString("image");
                p.actif = rs.getInt("actif") == 1; p.ordre = rs.getInt("ordre");
                p.composition = rs.getString("composition");
                return p;
            }
        }
    }
    public int ajouterProduit(String nom, int prix, int categorie, String image, boolean actif) throws Exception {
        return ajouterProduit(nom, prix, categorie, image, actif, "");
    }
    public int ajouterProduit(String nom, int prix, int categorie, String image, boolean actif,
                              String composition) throws Exception {
        if (prix <= 0) throw new IllegalArgumentException("Le prix doit être supérieur à 0 DA.");
        if (categorie < 0 || categorie >= CATEGORIES.length)
            throw new IllegalArgumentException("Catégorie invalide.");
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO produits(nom,prix,categorie,image,actif,composition,ordre) VALUES(?,?,?,?,?,?," +
                "(SELECT COALESCE(MAX(ordre),0)+1 FROM produits))", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, nom); ps.setInt(2, prix); ps.setInt(3, categorie);
            ps.setString(4, image); ps.setInt(5, actif ? 1 : 0);
            ps.setString(6, composition == null ? "" : composition.trim()); ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { return rs.next() ? rs.getInt(1) : -1; }
        }
    }
    public void modifierProduit(int id, String nom, int prix, int categorie, String image, boolean actif) throws Exception {
        Produit actuel = produit(id);
        modifierProduit(id, nom, prix, categorie, image, actif,
                actuel == null ? "" : actuel.composition);
    }
    public void modifierProduit(int id, String nom, int prix, int categorie, String image, boolean actif,
                                String composition) throws Exception {
        if (prix <= 0) throw new IllegalArgumentException("Le prix doit être supérieur à 0 DA.");
        if (categorie < 0 || categorie >= CATEGORIES.length)
            throw new IllegalArgumentException("Catégorie invalide.");
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE produits SET nom=?,prix=?,categorie=?,image=?,actif=?,composition=? WHERE id=?")) {
            ps.setString(1, nom); ps.setInt(2, prix); ps.setInt(3, categorie);
            ps.setString(4, image); ps.setInt(5, actif ? 1 : 0);
            ps.setString(6, composition == null ? "" : composition.trim()); ps.setInt(7, id);
            ps.executeUpdate();
        }
    }
    /** Change uniquement le prix courant d'un produit existant.
     *  Les ventes déjà enregistrées gardent leur prix dans lignes_vente :
     *  l'historique (journal, rapports, clôtures) n'est jamais réécrit. */
    public void modifierPrixProduit(int id, int prix) throws Exception {
        if (prix <= 0) throw new IllegalArgumentException("Le prix doit être supérieur à 0 DA.");
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE produits SET prix=? WHERE id=?")) {
            ps.setInt(1, prix); ps.setInt(2, id);
            if (ps.executeUpdate() == 0)
                throw new IllegalArgumentException("Produit introuvable.");
        }
    }

    // ---------- Ventes ----------
    public static final class Ligne {
        public String produit, composition; public int prix, quantite, produitId;
        public Ligne(String p, int pr, int q) { produit = p; prix = pr; quantite = q; composition = ""; }
        public Ligne(int produitId, String p, int pr, int q) {
            this.produitId = produitId; produit = p; prix = pr; quantite = q; composition = "";
        }
        public Ligne(int produitId, String p, int pr, int q, String composition) {
            this.produitId = produitId; produit = p; prix = pr; quantite = q;
            this.composition = composition == null ? "" : composition;
        }
        public int sousTotal() { return prix * quantite; }
    }
    public static final class Vente {
        public int id, total, recu, monnaie, remise;
        public String dateHeure, vendeur, remiseDetail; public boolean annulee;
        public List<Ligne> lignes = new ArrayList<>();
    }
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public int enregistrerVente(String vendeur, List<Ligne> lignes, int recu) throws Exception {
        return enregistrerVente(vendeur, lignes, recu, 0, null);
    }
    /** remise en DA, deja deduite du total (total = brut - remise). */
    public int enregistrerVente(String vendeur, List<Ligne> lignes, int recu, int remise, String remiseDetail) throws Exception {
        if (estCloture(LocalDate.now()))
            throw new IllegalStateException("Journée déjà clôturée (Z) : impossible d'enregistrer une nouvelle vente aujourd'hui.");
        int brut = 0; for (Ligne l : lignes) brut += l.sousTotal();
        remise = Math.max(0, Math.min(remise, brut));
        int total = brut - remise;
        boolean old = conn.getAutoCommit(); conn.setAutoCommit(false);
        try {
            int id;
            LocalDateTime maintenant = LocalDateTime.now();
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO ventes(date_heure,vendeur,total,recu,monnaie,remise,remise_detail)" +
                    " VALUES(?,?,?,?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, maintenant.format(FMT));
                ps.setString(2, vendeur); ps.setInt(3, total);
                ps.setInt(4, recu); ps.setInt(5, Math.max(0, recu - total));
                ps.setInt(6, remise); ps.setString(7, remiseDetail);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) { id = rs.next() ? rs.getInt(1) : -1; }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO lignes_vente(vente_id,produit,prix,quantite,produit_id,composition) VALUES(?,?,?,?,?,?)")) {
                for (Ligne l : lignes) {
                    ps.setInt(1, id); ps.setString(2, l.produit);
                    ps.setInt(3, l.prix); ps.setInt(4, l.quantite);
                    if (l.produitId > 0) ps.setInt(5, l.produitId); else ps.setNull(5, Types.INTEGER);
                    ps.setString(6, l.composition == null ? "" : l.composition);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            deduireRecettes(vendeur, id, lignes);
            conn.commit(); return id;
        } catch (Exception e) { conn.rollback(); throw e; }
        finally { conn.setAutoCommit(old); }
    }

    /** Ventes entre deux dates incluses (yyyy-MM-dd). */
    public List<Vente> ventes(LocalDate debut, LocalDate fin) throws Exception {
        List<Vente> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT * FROM ventes WHERE substr(date_heure,1,10) BETWEEN ? AND ? ORDER BY id DESC")) {
            ps.setString(1, debut.toString()); ps.setString(2, fin.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(lireVente(rs));
            }
        }
        for (Vente v : out) v.lignes = lignes(v.id);
        return out;
    }
    private Vente lireVente(ResultSet rs) throws Exception {
        Vente v = new Vente();
        v.id = rs.getInt("id"); v.dateHeure = rs.getString("date_heure");
        v.vendeur = rs.getString("vendeur"); v.total = rs.getInt("total");
        v.recu = rs.getInt("recu"); v.monnaie = rs.getInt("monnaie");
        v.annulee = rs.getInt("annulee") == 1;
        v.remise = rs.getInt("remise"); v.remiseDetail = rs.getString("remise_detail");
        return v;
    }
    /** Une vente complete (avec lignes), ou null si introuvable. */
    public Vente vente(int id) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM ventes WHERE id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                Vente v = lireVente(rs);
                v.lignes = lignes(v.id);
                return v;
            }
        }
    }
    public List<Ligne> lignes(int venteId) throws Exception {
        List<Ligne> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT * FROM lignes_vente WHERE vente_id=? ORDER BY id")) {
            ps.setInt(1, venteId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new Ligne(rs.getInt("produit_id"), rs.getString("produit"),
                        rs.getInt("prix"), rs.getInt("quantite"), rs.getString("composition")));
            }
        }
        return out;
    }
    public void annulerVente(int id) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT substr(date_heure,1,10) FROM ventes WHERE id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && estCloture(LocalDate.parse(rs.getString(1))))
                    throw new IllegalStateException("Journée clôturée (Z) : cette vente ne peut plus être annulée.");
            }
        }
        try (PreparedStatement ps = conn.prepareStatement("UPDATE ventes SET annulee=1 WHERE id=?")) {
            ps.setInt(1, id); ps.executeUpdate();
        }
    }

    // ---------- Fond de caisse, cloture Z, tickets en attente ----------
    public int fondCaisse() {
        try { return Integer.parseInt(getSetting("fond_caisse", "0")); } catch (Exception e) { return 0; }
    }
    public void setFondCaisse(int fond) throws Exception {
        setSetting("fond_caisse", String.valueOf(Math.max(0, fond)));
        setSetting("fond_date", LocalDate.now().toString());
    }
    public static final class Cloture {
        public int id, tickets, ca, annulations, remises, fond, especesAttendues, achats;
        public String date, dateHeure, utilisateur;
    }
    public boolean estCloture(LocalDate jour) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM clotures WHERE date=?")) {
            ps.setString(1, jour.toString());
            try (ResultSet rs = ps.executeQuery()) { return rs.next() && rs.getInt(1) > 0; }
        }
    }
    /** Recap du jour sans enregistrer (pour l'ecran de cloture). especes = fond + CA net (remises deja deduites). */
    public Cloture recapJour(LocalDate jour, int fond) throws Exception {
        Cloture c = new Cloture(); c.date = jour.toString(); c.fond = Math.max(0, fond);
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*), COALESCE(SUM(total),0), COALESCE(SUM(remise),0) FROM ventes" +
                " WHERE annulee=0 AND substr(date_heure,1,10)=?")) {
            ps.setString(1, c.date);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) { c.tickets = rs.getInt(1); c.ca = rs.getInt(2); c.remises = rs.getInt(3); }
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM ventes WHERE annulee=1 AND substr(date_heure,1,10)=?")) {
            ps.setString(1, c.date);
            try (ResultSet rs = ps.executeQuery()) { if (rs.next()) c.annulations = rs.getInt(1); }
        }
        // Achats du jour : affiches au Z, mais PAS deduits des especes
        // attendues (paiement fournisseur pas forcement depuis le tiroir).
        c.achats = (int) Math.round(totalAchats(jour, jour, null));
        c.especesAttendues = c.fond + c.ca;
        return c;
    }
    public Cloture cloturerJournee(LocalDate jour, int fond, String utilisateur) throws Exception {
        if (estCloture(jour))
            throw new IllegalStateException("La journée du " + jour + " est déjà clôturée.");
        Cloture c = recapJour(jour, fond);
        c.dateHeure = LocalDateTime.now().format(FMT); c.utilisateur = utilisateur;
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO clotures(date,date_heure,tickets,ca,annulations,remises,fond,especes_attendues,utilisateur,achats)" +
                " VALUES(?,?,?,?,?,?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, c.date); ps.setString(2, c.dateHeure); ps.setInt(3, c.tickets);
            ps.setInt(4, c.ca); ps.setInt(5, c.annulations); ps.setInt(6, c.remises);
            ps.setInt(7, c.fond); ps.setInt(8, c.especesAttendues); ps.setString(9, utilisateur);
            ps.setInt(10, c.achats);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { if (rs.next()) c.id = rs.getInt(1); }
        }
        return c;
    }
    public List<Cloture> clotures() throws Exception {
        List<Cloture> out = new ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM clotures ORDER BY date DESC")) {
            while (rs.next()) {
                Cloture c = new Cloture();
                c.id = rs.getInt("id"); c.date = rs.getString("date"); c.dateHeure = rs.getString("date_heure");
                c.tickets = rs.getInt("tickets"); c.ca = rs.getInt("ca");
                c.annulations = rs.getInt("annulations"); c.remises = rs.getInt("remises");
                c.fond = rs.getInt("fond"); c.especesAttendues = rs.getInt("especes_attendues");
                c.achats = rs.getInt("achats");
                c.utilisateur = rs.getString("utilisateur");
                out.add(c);
            }
        }
        return out;
    }
    public static final class TicketAttente {
        public int id, total, remise; public String dateHeure, remiseDetail;
        public List<Ligne> lignes = new ArrayList<>();
    }
    public int mettreEnAttente(List<Ligne> lignes, int remise, String remiseDetail) throws Exception {
        int brut = 0; for (Ligne l : lignes) brut += l.sousTotal();
        remise = Math.max(0, Math.min(remise, brut));
        boolean old = conn.getAutoCommit(); conn.setAutoCommit(false);
        try {
            int id;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO tickets_attente(date_heure,total,remise,remise_detail) VALUES(?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, LocalDateTime.now().format(FMT));
                ps.setInt(2, brut - remise); ps.setInt(3, remise); ps.setString(4, remiseDetail);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) { id = rs.next() ? rs.getInt(1) : -1; }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO lignes_attente(ticket_id,produit,prix,quantite,produit_id,composition) VALUES(?,?,?,?,?,?)")) {
                for (Ligne l : lignes) {
                    ps.setInt(1, id); ps.setString(2, l.produit); ps.setInt(3, l.prix); ps.setInt(4, l.quantite);
                    if (l.produitId > 0) ps.setInt(5, l.produitId); else ps.setNull(5, Types.INTEGER);
                    ps.setString(6, l.composition == null ? "" : l.composition);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            conn.commit(); return id;
        } catch (Exception e) { conn.rollback(); throw e; }
        finally { conn.setAutoCommit(old); }
    }
    public List<TicketAttente> ticketsAttente() throws Exception {
        List<TicketAttente> out = new ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM tickets_attente ORDER BY id")) {
            while (rs.next()) {
                TicketAttente t = new TicketAttente();
                t.id = rs.getInt("id"); t.dateHeure = rs.getString("date_heure");
                t.total = rs.getInt("total"); t.remise = rs.getInt("remise");
                t.remiseDetail = rs.getString("remise_detail");
                out.add(t);
            }
        }
        for (TicketAttente t : out) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT * FROM lignes_attente WHERE ticket_id=? ORDER BY id")) {
                ps.setInt(1, t.id);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) t.lignes.add(new Ligne(rs.getInt("produit_id"),
                            rs.getString("produit"), rs.getInt("prix"), rs.getInt("quantite"),
                            rs.getString("composition")));
                }
            }
        }
        return out;
    }
    public void supprimerAttente(int id) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM lignes_attente WHERE ticket_id=?")) {
            ps.setInt(1, id); ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM tickets_attente WHERE id=?")) {
            ps.setInt(1, id); ps.executeUpdate();
        }
    }

    // ---------- Reglages ----------
    public String getSetting(String cle, String defaut) {
        try (PreparedStatement ps = conn.prepareStatement("SELECT valeur FROM reglages WHERE cle=?")) {
            ps.setString(1, cle);
            try (ResultSet rs = ps.executeQuery()) { if (rs.next()) return rs.getString(1); }
        } catch (Exception ignored) { }
        return defaut;
    }
    public void setSetting(String cle, String valeur) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO reglages(cle,valeur) VALUES(?,?) ON CONFLICT(cle) DO UPDATE SET valeur=excluded.valeur")) {
            ps.setString(1, cle); ps.setString(2, valeur); ps.executeUpdate();
        }
    }
    public boolean getBool(String cle) { return "1".equals(getSetting(cle, "0")); }

    // ---------- PIN (hache sale, jamais en clair) ----------
    public void definirPin(String nom, String pin) throws Exception {
        byte[] sel = new byte[16]; new SecureRandom().nextBytes(sel);
        String selHex = hex(sel);
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE utilisateurs SET pin_hash=?, sel=? WHERE nom=?")) {
            ps.setString(1, hash(pin, selHex)); ps.setString(2, selHex); ps.setString(3, nom);
            ps.executeUpdate();
        }
    }
    /** Retourne le role si le PIN correspond a un utilisateur, sinon null. */
    public String[] verifierPin(String pin) throws Exception {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT nom,role,pin_hash,sel FROM utilisateurs WHERE pin_hash IS NOT NULL")) {
            while (rs.next()) {
                if (hash(pin, rs.getString("sel")).equals(rs.getString("pin_hash")))
                    return new String[]{rs.getString("nom"), rs.getString("role")};
            }
        }
        return null;
    }
    public boolean aucunPinDefini() throws Exception {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM utilisateurs WHERE pin_hash IS NOT NULL")) {
            return rs.next() && rs.getInt(1) == 0;
        }
    }
    private static String hash(String pin, String sel) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        // Iteration simple (PBKDF2-like leger, suffisant pour un PIN local hors ligne)
        byte[] h = (sel + ":" + pin).getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < 10000; i++) h = md.digest(h);
        return hex(h);
    }
    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    // ---------- Stock : ingredients, mouvements, achats, recettes ----------
    public static final class Ingredient {
        public int id; public String nom, unite;
        public double quantite, seuil, coutUnitaire;
        public boolean alerte() { return seuil > 0 && quantite <= seuil; }
        public double valeur() { return quantite * coutUnitaire; }
    }
    private void seedIngredients() throws Exception {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM ingredients")) {
            if (rs.next() && rs.getInt(1) > 0) return;
        }
        // Noms courants seulement : quantites et couts a 0, a remplir par l'admin.
        String[][] noms = {
            {"Poulet shawarma","kg"},{"Crispy","kg"},{"Frites","kg"},{"Riz","kg"},
            {"Salade","kg"},{"Sauce toumia","L"},{"Sauce fromagère","L"},
            {"Tortilla","pièce"},{"Pain sandwich","pièce"},{"Canettes","pièce"},
            {"Boissons 1L","pièce"},{"Fromage","kg"}};
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT OR IGNORE INTO ingredients(nom,unite) VALUES(?,?)")) {
            for (String[] n : noms) { ps.setString(1, n[0]); ps.setString(2, n[1]); ps.addBatch(); }
            ps.executeBatch();
        }
    }
    public List<Ingredient> ingredients() throws Exception {
        List<Ingredient> out = new ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM ingredients ORDER BY nom")) {
            while (rs.next()) out.add(lireIngredient(rs));
        }
        return out;
    }
    public Ingredient ingredient(int id) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM ingredients WHERE id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? lireIngredient(rs) : null; }
        }
    }
    private Ingredient lireIngredient(ResultSet rs) throws Exception {
        Ingredient i = new Ingredient();
        i.id = rs.getInt("id"); i.nom = rs.getString("nom"); i.unite = rs.getString("unite");
        i.quantite = rs.getDouble("quantite"); i.seuil = rs.getDouble("seuil");
        i.coutUnitaire = rs.getDouble("cout_unitaire");
        return i;
    }
    public int ajouterIngredient(String nom, String unite, double seuil) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO ingredients(nom,unite,seuil) VALUES(?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, nom); ps.setString(2, unite); ps.setDouble(3, seuil); ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { return rs.next() ? rs.getInt(1) : -1; }
        }
    }
    public void modifierIngredient(int id, String nom, String unite, double seuil, double coutUnitaire) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE ingredients SET nom=?,unite=?,seuil=?,cout_unitaire=? WHERE id=?")) {
            ps.setString(1, nom); ps.setString(2, unite); ps.setDouble(3, seuil);
            ps.setDouble(4, coutUnitaire); ps.setInt(5, id); ps.executeUpdate();
        }
    }
    /** type : entree / sortie / ajustement (ajustement : quantite = nouvelle quantite en stock). */
    public void mouvementStock(int ingredientId, String type, double quantite, String motif, String utilisateur) throws Exception {
        Ingredient i = ingredient(ingredientId);
        if (i == null) throw new IllegalArgumentException("Ingrédient introuvable");
        double delta;
        switch (type) {
            case "entree": delta = Math.abs(quantite); break;
            case "sortie": delta = -Math.abs(quantite); break;
            case "ajustement": delta = quantite - i.quantite; break;
            default: throw new IllegalArgumentException("Type de mouvement inconnu : " + type);
        }
        boolean old = conn.getAutoCommit(); conn.setAutoCommit(false);
        try {
            majQuantite(ingredientId, i.quantite + delta);
            insererMouvement(ingredientId, type, type.equals("ajustement") ? quantite : Math.abs(quantite), motif, utilisateur);
            conn.commit();
        } catch (Exception e) { conn.rollback(); throw e; }
        finally { conn.setAutoCommit(old); }
    }
    private void majQuantite(int id, double q) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE ingredients SET quantite=? WHERE id=?")) {
            ps.setDouble(1, q); ps.setInt(2, id); ps.executeUpdate();
        }
    }
    private void insererMouvement(int ingredientId, String type, double quantite, String motif, String utilisateur) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO mouvements_stock(date_heure,ingredient_id,type,quantite,motif,utilisateur) VALUES(?,?,?,?,?,?)")) {
            ps.setString(1, LocalDateTime.now().format(FMT)); ps.setInt(2, ingredientId);
            ps.setString(3, type); ps.setDouble(4, quantite); ps.setString(5, motif);
            ps.setString(6, utilisateur); ps.executeUpdate();
        }
    }
    public static final class Mouvement {
        public String dateHeure, ingredient, type, motif, utilisateur; public double quantite;
    }
    public List<Mouvement> mouvements(int limite) throws Exception {
        List<Mouvement> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT m.*, i.nom AS ing FROM mouvements_stock m JOIN ingredients i ON i.id=m.ingredient_id" +
                " ORDER BY m.id DESC LIMIT ?")) {
            ps.setInt(1, limite);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Mouvement m = new Mouvement();
                    m.dateHeure = rs.getString("date_heure"); m.ingredient = rs.getString("ing");
                    m.type = rs.getString("type"); m.quantite = rs.getDouble("quantite");
                    m.motif = rs.getString("motif"); m.utilisateur = rs.getString("utilisateur");
                    out.add(m);
                }
            }
        }
        return out;
    }
    // ---------- Achats quotidiens (Stock > Achats du jour) ----------
    // Un achat = ce que le proprietaire achete chaque jour. Deux modes
    // explicites : lie a un ingredient (stock + cout moyen pondere) ou
    // depense seulement (article libre : gaz, emballage, legumes non
    // suivis...), sans stock fictif. Meme table que les anciens achats
    // fournisseurs, etendue par migration.
    public static final String[] CATEGORIES_ACHAT = {
        "Ingrédients", "Boissons", "Emballage", "Autre"
    };
    public static final class Achat {
        public int id; public Integer ingredientId;
        public String dateHeure, article, categorie, unite, fournisseur, note, utilisateur;
        public double quantite, prixUnitaire, coutTotal;
        public boolean stockLie() { return ingredientId != null && ingredientId > 0; }
        public LocalDate date() { return LocalDate.parse(dateHeure.substring(0, 10)); }
    }
    private Achat lireAchat(ResultSet rs) throws Exception {
        Achat a = new Achat();
        a.id = rs.getInt("id"); a.dateHeure = rs.getString("date_heure");
        int ing = rs.getInt("ingredient_id");
        a.ingredientId = rs.wasNull() || ing <= 0 ? null : ing;
        a.article = rs.getString("article"); a.categorie = rs.getString("categorie");
        a.unite = rs.getString("unite"); a.fournisseur = rs.getString("fournisseur");
        a.note = rs.getString("note"); a.utilisateur = rs.getString("utilisateur");
        a.quantite = rs.getDouble("quantite"); a.prixUnitaire = rs.getDouble("prix_unitaire");
        a.coutTotal = rs.getDouble("cout_total");
        return a;
    }
    public Achat achatParId(int id) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM achats WHERE id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? lireAchat(rs) : null; }
        }
    }
    /** Achats entre deux dates incluses, recherche libre optionnelle
     *  (article / fournisseur / categorie / note). Plus recents d'abord. */
    public List<Achat> achats(LocalDate debut, LocalDate fin, String recherche) throws Exception {
        List<Achat> out = new ArrayList<>();
        String sql = "SELECT * FROM achats WHERE substr(date_heure,1,10) BETWEEN ? AND ?";
        boolean cherche = recherche != null && !recherche.trim().isEmpty();
        if (cherche) sql += " AND (article LIKE ? OR fournisseur LIKE ? OR categorie LIKE ? OR note LIKE ?)";
        sql += " ORDER BY date_heure DESC, id DESC";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, debut.toString()); ps.setString(2, fin.toString());
            if (cherche) {
                String like = "%" + recherche.trim() + "%";
                for (int i = 3; i <= 6; i++) ps.setString(i, like);
            }
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(lireAchat(rs)); }
        }
        return out;
    }
    public double totalAchats(LocalDate debut, LocalDate fin, String recherche) throws Exception {
        double total = 0;
        for (Achat a : achats(debut, fin, recherche)) total += a.coutTotal;
        return total;
    }
    /** Bilan simple demande par le proprietaire : ventes (CA net, remises
     *  deja deduites, annulations exclues) - achats (depenses) =
     *  difference. Ce n'est PAS un benefice net : loyer, salaires et
     *  autres depenses n'y sont que si saisies en achats « Autre ». */
    public static final class Bilan {
        public long ventes; public double achats;
        public double difference() { return ventes - achats; }
    }
    public Bilan bilan(LocalDate debut, LocalDate fin) throws Exception {
        Bilan b = new Bilan();
        b.ventes = caPeriode(debut, fin);
        b.achats = totalAchats(debut, fin, null);
        return b;
    }


    private void verifierAchat(LocalDate date, String article, double quantite,
                                double prixUnitaire) throws Exception {
        if (date == null) throw new IllegalArgumentException("Date d'achat requise.");
        if (date.isAfter(LocalDate.now()))
            throw new IllegalArgumentException("La date d'achat ne peut pas être dans le futur.");
        if (article == null || article.trim().isEmpty())
            throw new IllegalArgumentException("Nom de l'article requis.");
        if (!(quantite > 0) || Double.isNaN(quantite) || Double.isInfinite(quantite))
            throw new IllegalArgumentException("La quantité doit être supérieure à 0.");
        if (!(prixUnitaire > 0) || Double.isNaN(prixUnitaire) || Double.isInfinite(prixUnitaire))
            throw new IllegalArgumentException("Le prix unitaire doit être supérieur à 0 DA.");
        if (estCloture(date))
            throw new IllegalStateException("Journée du " + date + " déjà clôturée (Z) : "
                    + "impossible d'ajouter ou modifier un achat ce jour-là.");
    }
    /** Applique l'effet stock d'un achat lie (quantite +, cout moyen
     *  pondere). A appeler dans une transaction. */
    private void appliquerAchatStock(Achat a, String utilisateur) throws Exception {
        if (!a.stockLie()) return;
        Ingredient i = ingredient(a.ingredientId);
        if (i == null) throw new IllegalArgumentException("Ingrédient introuvable");
        double nouvelleQte = i.quantite + a.quantite;
        double nouveauCout = (i.quantite > 0 && i.coutUnitaire > 0)
                ? (i.quantite * i.coutUnitaire + a.coutTotal) / nouvelleQte
                : a.coutTotal / a.quantite;
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE ingredients SET quantite=?, cout_unitaire=? WHERE id=?")) {
            ps.setDouble(1, nouvelleQte); ps.setDouble(2, nouveauCout);
            ps.setInt(3, i.id); ps.executeUpdate();
        }
        insererMouvement(i.id, "entree", a.quantite,
                "Achat — " + a.article
                + (a.fournisseur == null || a.fournisseur.isEmpty() ? "" : " (" + a.fournisseur + ")"),
                utilisateur);
    }
    /** Inverse exact de appliquerAchatStock. Refuse proprement si le
     *  stock achete a deja ete consomme (jamais de negatif silencieux,
     *  jamais de valeur de stock negative). Dans une transaction. */
    private void inverserAchatStock(Achat a, String utilisateur) throws Exception {
        if (!a.stockLie()) return;
        Ingredient i = ingredient(a.ingredientId);
        if (i == null) throw new IllegalArgumentException("Ingrédient introuvable");
        double nouvelleQte = i.quantite - a.quantite;
        double nouvelleValeur = i.quantite * i.coutUnitaire - a.coutTotal;
        if (nouvelleQte < -0.000001 || nouvelleValeur < -0.01)
            throw new IllegalStateException("Impossible de retirer cet achat : le stock de « "
                    + i.nom + " » a déjà été consommé (reste " + i.quantite + " " + i.unite
                    + ", achat de " + a.quantite + " " + a.unite + "). "
                    + "Corrigez d'abord le stock par un ajustement si besoin.");
        if (nouvelleQte < 0) nouvelleQte = 0;
        double nouveauCout = nouvelleQte > 0.000001
                ? Math.max(0, nouvelleValeur) / nouvelleQte : 0;
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE ingredients SET quantite=?, cout_unitaire=? WHERE id=?")) {
            ps.setDouble(1, nouvelleQte); ps.setDouble(2, nouveauCout);
            ps.setInt(3, i.id); ps.executeUpdate();
        }
        insererMouvement(i.id, "sortie", a.quantite,
                "Annulation achat — " + a.article, utilisateur);
    }
    private Achat preparerAchat(LocalDate date, String article, String categorie,
                                double quantite, String unite, double prixUnitaire,
                                String fournisseur, String note, Integer ingredientId,
                                String utilisateur) throws Exception {
        Achat a = new Achat();
        a.article = article == null ? "" : article.trim();
        a.categorie = categorie == null || categorie.trim().isEmpty()
                ? "Autre" : categorie.trim();
        a.unite = unite == null || unite.trim().isEmpty() ? "pièce" : unite.trim();
        a.quantite = quantite; a.prixUnitaire = prixUnitaire;
        a.coutTotal = quantite * prixUnitaire;
        a.fournisseur = fournisseur == null ? "" : fournisseur.trim();
        a.note = note == null ? "" : note.trim();
        a.ingredientId = ingredientId != null && ingredientId > 0 ? ingredientId : null;
        a.utilisateur = utilisateur;
        if (a.stockLie()) {
            Ingredient i = ingredient(a.ingredientId);
            if (i == null) throw new IllegalArgumentException("Ingrédient introuvable");
            // Lie au stock : article et unite sont ceux de l'ingredient,
            // sinon quantite/cout moyen n'auraient aucun sens.
            a.article = i.nom; a.unite = i.unite;
        }
        verifierAchat(date, a.article, a.quantite, a.prixUnitaire);
        return a;
    }
    /** Ajoute un achat quotidien. ingredientId null = depense seulement. */
    public int ajouterAchat(LocalDate date, String article, String categorie,
                            double quantite, String unite, double prixUnitaire,
                            String fournisseur, String note, Integer ingredientId,
                            String utilisateur) throws Exception {
        Achat a = preparerAchat(date, article, categorie, quantite, unite,
                prixUnitaire, fournisseur, note, ingredientId, utilisateur);
        a.dateHeure = LocalDateTime.of(date, java.time.LocalTime.now()).format(FMT);
        boolean old = conn.getAutoCommit(); conn.setAutoCommit(false);
        try {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO achats(date_heure,fournisseur,ingredient_id,quantite,cout_total," +
                    "article,categorie,unite,prix_unitaire,note,utilisateur) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, a.dateHeure); ps.setString(2, a.fournisseur);
                if (a.stockLie()) ps.setInt(3, a.ingredientId); else ps.setNull(3, Types.INTEGER);
                ps.setDouble(4, a.quantite); ps.setDouble(5, a.coutTotal);
                ps.setString(6, a.article); ps.setString(7, a.categorie);
                ps.setString(8, a.unite); ps.setDouble(9, a.prixUnitaire);
                ps.setString(10, a.note); ps.setString(11, a.utilisateur);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) { a.id = rs.next() ? rs.getInt(1) : -1; }
            }
            appliquerAchatStock(a, utilisateur);
            conn.commit(); return a.id;
        } catch (Exception e) { conn.rollback(); throw e; }
        finally { conn.setAutoCommit(old); }
    }
    /** Modifie un achat : inverse l'ancien effet stock, applique le
     *  nouveau, atomiquement. Journee cloturee (ancienne ou nouvelle
     *  date) = refuse, comme les ventes. */
    public void modifierAchat(int id, LocalDate date, String article, String categorie,
                              double quantite, String unite, double prixUnitaire,
                              String fournisseur, String note, Integer ingredientId,
                              String utilisateur) throws Exception {
        Achat ancien = achatParId(id);
        if (ancien == null) throw new IllegalArgumentException("Achat introuvable.");
        if (estCloture(ancien.date()))
            throw new IllegalStateException("Journée du " + ancien.date()
                    + " déjà clôturée (Z) : achat non modifiable.");
        Achat a = preparerAchat(date, article, categorie, quantite, unite,
                prixUnitaire, fournisseur, note, ingredientId, utilisateur);
        a.id = id;
        // Garde l'heure d'origine (la date peut changer).
        a.dateHeure = date + ancien.dateHeure.substring(10);
        boolean old = conn.getAutoCommit(); conn.setAutoCommit(false);
        try {
            inverserAchatStock(ancien, utilisateur);
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE achats SET date_heure=?,fournisseur=?,ingredient_id=?,quantite=?," +
                    "cout_total=?,article=?,categorie=?,unite=?,prix_unitaire=?,note=?,utilisateur=? " +
                    "WHERE id=?")) {
                ps.setString(1, a.dateHeure); ps.setString(2, a.fournisseur);
                if (a.stockLie()) ps.setInt(3, a.ingredientId); else ps.setNull(3, Types.INTEGER);
                ps.setDouble(4, a.quantite); ps.setDouble(5, a.coutTotal);
                ps.setString(6, a.article); ps.setString(7, a.categorie);
                ps.setString(8, a.unite); ps.setDouble(9, a.prixUnitaire);
                ps.setString(10, a.note); ps.setString(11, a.utilisateur);
                ps.setInt(12, id); ps.executeUpdate();
            }
            appliquerAchatStock(a, utilisateur);
            conn.commit();
        } catch (Exception e) { conn.rollback(); throw e; }
        finally { conn.setAutoCommit(old); }
    }
    /** Supprime un achat et inverse son effet stock (refus explique si
     *  deja consomme). Journee cloturee = refuse. */
    public void supprimerAchat(int id, String utilisateur) throws Exception {
        Achat ancien = achatParId(id);
        if (ancien == null) throw new IllegalArgumentException("Achat introuvable.");
        if (estCloture(ancien.date()))
            throw new IllegalStateException("Journée du " + ancien.date()
                    + " déjà clôturée (Z) : achat non supprimable.");
        boolean old = conn.getAutoCommit(); conn.setAutoCommit(false);
        try {
            inverserAchatStock(ancien, utilisateur);
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM achats WHERE id=?")) {
                ps.setInt(1, id); ps.executeUpdate();
            }
            conn.commit();
        } catch (Exception e) { conn.rollback(); throw e; }
        finally { conn.setAutoCommit(old); }
    }
    /** Ancien achat fournisseur (compatibilite) : achat du jour lie au
     *  stock, cout total donne. */
    public void achat(String fournisseur, int ingredientId, double quantite, double coutTotal, String utilisateur) throws Exception {
        if (quantite <= 0) throw new IllegalArgumentException("Quantité d'achat invalide");
        ajouterAchat(LocalDate.now(), "", "Ingrédients", quantite, "",
                coutTotal / quantite, fournisseur, "", ingredientId, utilisateur);
    }
    public List<Ingredient> alertesStock() throws Exception {
        List<Ingredient> out = new ArrayList<>();
        for (Ingredient i : ingredients()) if (i.alerte()) out.add(i);
        return out;
    }
    // Recettes : produit -> ingredients (quantite par unite vendue)
    public Map<Integer, Double> recette(int produitId) throws Exception {
        Map<Integer, Double> out = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT ingredient_id, quantite FROM recettes WHERE produit_id=?")) {
            ps.setInt(1, produitId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.put(rs.getInt(1), rs.getDouble(2));
            }
        }
        return out;
    }
    public void definirRecette(int produitId, Map<Integer, Double> lignes) throws Exception {
        boolean old = conn.getAutoCommit(); conn.setAutoCommit(false);
        try {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM recettes WHERE produit_id=?")) {
                ps.setInt(1, produitId); ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO recettes(produit_id,ingredient_id,quantite) VALUES(?,?,?)")) {
                for (Map.Entry<Integer, Double> e : lignes.entrySet()) {
                    if (e.getValue() <= 0) continue;
                    ps.setInt(1, produitId); ps.setInt(2, e.getKey()); ps.setDouble(3, e.getValue());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            conn.commit();
        } catch (Exception e) { conn.rollback(); throw e; }
        finally { conn.setAutoCommit(old); }
    }
    /** Deduit les ingredients des recettes. Ne bloque JAMAIS la vente (stock negatif tolere). */
    private void deduireRecettes(String vendeur, int venteId, List<Ligne> lignes) throws Exception {
        for (Ligne l : lignes) {
            int pid = l.produitId;
            if (pid <= 0) { // retrouver par nom (anciennes lignes / selftest)
                try (PreparedStatement ps = conn.prepareStatement("SELECT id FROM produits WHERE nom=?")) {
                    ps.setString(1, l.produit);
                    try (ResultSet rs = ps.executeQuery()) { if (rs.next()) pid = rs.getInt(1); }
                }
            }
            if (pid <= 0) continue;
            for (Map.Entry<Integer, Double> e : recette(pid).entrySet()) {
                double besoin = e.getValue() * l.quantite;
                Ingredient i = ingredient(e.getKey());
                if (i == null) continue;
                majQuantite(i.id, i.quantite - besoin);
                insererMouvement(i.id, "vente", besoin, "Ticket N°" + venteId + " — " + l.produit, vendeur);
            }
        }
    }

    // ---------- Rapports ----------
    public static final class Agregat {
        public String nom; public int quantite; public long ca;
    }
    public static final class Rapport {
        public long ca, remises; public int tickets;
        public List<Agregat> meilleuresVentes = new ArrayList<>();
        public List<Agregat> parCategorie = new ArrayList<>();
        public List<Agregat> parVendeur = new ArrayList<>();
        public double coutEstime, caCouvert; // marge estimee sur la partie couverte par les recettes
        // Achats (depenses) de la periode : ligne SEPAREE, jamais deduite
        // une deuxieme fois de la marge (le cout ingredient y est deja
        // estime via les recettes quand elles existent).
        public double achatsDepenses; public int achatsNombre;
        public double margeEstimee() { return caCouvert - coutEstime; }
        public double couverturePct() { return ca == 0 ? 0 : 100.0 * caCouvert / ca; }
        public double ticketMoyen() { return tickets == 0 ? 0 : (double) ca / tickets; }
    }
    public Rapport rapport(LocalDate debut, LocalDate fin) throws Exception {
        Rapport r = new Rapport();
        String d = debut.toString(), f = fin.toString();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COALESCE(SUM(total),0), COUNT(*) FROM ventes WHERE annulee=0" +
                " AND substr(date_heure,1,10) BETWEEN ? AND ?")) {
            ps.setString(1, d); ps.setString(2, f);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) { r.ca = rs.getLong(1); r.tickets = rs.getInt(2); }
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COALESCE(SUM(remise),0) FROM ventes WHERE annulee=0" +
                " AND substr(date_heure,1,10) BETWEEN ? AND ?")) {
            ps.setString(1, d); ps.setString(2, f);
            try (ResultSet rs = ps.executeQuery()) { if (rs.next()) r.remises = rs.getLong(1); }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COALESCE(SUM(cout_total),0), COUNT(*) FROM achats" +
                " WHERE substr(date_heure,1,10) BETWEEN ? AND ?")) {
            ps.setString(1, d); ps.setString(2, f);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) { r.achatsDepenses = rs.getDouble(1); r.achatsNombre = rs.getInt(2); }
            }
        }
        r.meilleuresVentes = agregats(
            "SELECT l.produit, SUM(l.quantite), SUM(l.prix*l.quantite) FROM lignes_vente l" +
            " JOIN ventes v ON v.id=l.vente_id WHERE v.annulee=0" +
            " AND substr(v.date_heure,1,10) BETWEEN ? AND ? GROUP BY l.produit ORDER BY 3 DESC", d, f);
        r.parVendeur = agregats(
            "SELECT vendeur, COUNT(*), SUM(total) FROM ventes WHERE annulee=0" +
            " AND substr(date_heure,1,10) BETWEEN ? AND ? GROUP BY vendeur ORDER BY 3 DESC", d, f);
        // Par categorie (via produit_id, repli par nom)
        Map<String, Agregat> cats = new LinkedHashMap<>();
        for (String c : CATEGORIES) { Agregat a = new Agregat(); a.nom = c; cats.put(c, a); }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT p.categorie, SUM(l.quantite), SUM(l.prix*l.quantite) FROM lignes_vente l" +
                " JOIN ventes v ON v.id=l.vente_id LEFT JOIN produits p" +
                "   ON p.id=l.produit_id OR (l.produit_id IS NULL AND p.nom=l.produit)" +
                " WHERE v.annulee=0 AND substr(v.date_heure,1,10) BETWEEN ? AND ?" +
                " GROUP BY p.categorie")) {
            ps.setString(1, d); ps.setString(2, f);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int cat = rs.getInt(1);
                    String nom = rs.wasNull() || cat < 0 || cat >= CATEGORIES.length ? "Autre" : CATEGORIES[cat];
                    Agregat a = cats.computeIfAbsent(nom, k -> { Agregat x = new Agregat(); x.nom = k; return x; });
                    a.quantite += rs.getInt(2); a.ca += rs.getLong(3);
                }
            }
        }
        r.parCategorie = new ArrayList<>(cats.values());
        // Cout estime via recettes (partie couverte seulement)
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT l.prix, l.quantite, rec.quantite, i.cout_unitaire FROM lignes_vente l" +
                " JOIN ventes v ON v.id=l.vente_id" +
                " JOIN produits p ON p.id=l.produit_id OR (l.produit_id IS NULL AND p.nom=l.produit)" +
                " JOIN recettes rec ON rec.produit_id=p.id" +
                " JOIN ingredients i ON i.id=rec.ingredient_id" +
                " WHERE v.annulee=0 AND substr(v.date_heure,1,10) BETWEEN ? AND ?")) {
            ps.setString(1, d); ps.setString(2, f);
            Set<String> lignesCouvertes = new HashSet<>();
            try (ResultSet rs = ps.executeQuery()) {
                // chaque ligne de recette ajoute son cout ; le CA couvert compte une fois par ligne de vente
                // -> on recalcule le CA couvert separement ci-dessous
                while (rs.next())
                    r.coutEstime += rs.getInt(2) * rs.getDouble(3) * rs.getDouble(4);
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COALESCE(SUM(l.prix*l.quantite),0) FROM lignes_vente l" +
                " JOIN ventes v ON v.id=l.vente_id" +
                " JOIN produits p ON p.id=l.produit_id OR (l.produit_id IS NULL AND p.nom=l.produit)" +
                " WHERE v.annulee=0 AND substr(v.date_heure,1,10) BETWEEN ? AND ?" +
                " AND EXISTS (SELECT 1 FROM recettes rec WHERE rec.produit_id=p.id)")) {
            ps.setString(1, d); ps.setString(2, f);
            try (ResultSet rs = ps.executeQuery()) { if (rs.next()) r.caCouvert = rs.getDouble(1); }
        }
        return r;
    }
    private List<Agregat> agregats(String sql, String d, String f) throws Exception {
        List<Agregat> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, d); ps.setString(2, f);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Agregat a = new Agregat();
                    a.nom = rs.getString(1); a.quantite = rs.getInt(2); a.ca = rs.getLong(3);
                    out.add(a);
                }
            }
        }
        return out;
    }
    public long caPeriode(LocalDate debut, LocalDate fin) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COALESCE(SUM(total),0) FROM ventes WHERE annulee=0" +
                " AND substr(date_heure,1,10) BETWEEN ? AND ?")) {
            ps.setString(1, debut.toString()); ps.setString(2, fin.toString());
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getLong(1) : 0; }
        }
    }

    // ---------- Sauvegarde / restauration ----------
    // Principe (demande kindmops : « المهم التطبيق يدير سوفقارد باش ما
    // يروحوش صوالحه ») : la sauvegarde automatique marche TOUJOURS, sans
    // aucune configuration. Archive ZIP complete (base SQLite coherente
    // via VACUUM INTO + photos produits jointes par l'admin), ecrite en
    // temporaire puis renommee (atomique : jamais d'archive a moitie
    // ecrite sous son nom final), 7 copies conservees.
    //  1) Locale, toujours : <donnees>/sauvegardes (survit a la
    //     desinstallation / mise a jour, comme les donnees).
    //  2) Externe, en plus, si un dossier 2e disque / USB est configure :
    //     copie de la meme archive, 7 copies. USB absente = avertissement
    //     clair dans Reglages, jamais bloquant, la locale est faite.
    public File fichierDb() { return new File(dataDir, "caisse.db"); }
    public File dossierSauvegardesLocales() { return new File(dataDir, "sauvegardes"); }
    public File dossierImages() { return new File(dataDir, "images"); }

    public static final class ResultatSauvegarde {
        public File locale;      // archive locale, toujours creee
        public File externe;     // copie externe, ou null
        public String avertissement; // ex. USB absente, ou null
    }

    private static void deplacerAtomique(File tmp, File cible) throws Exception {
        try {
            Files.move(tmp.toPath(), cible.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp.toPath(), cible.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
    private static void supprimerRecursif(File f) {
        if (f == null || !f.exists()) return;
        File[] enfants = f.listFiles();
        if (enfants != null) for (File e : enfants) supprimerRecursif(e);
        f.delete();
    }
    private void rotationSauvegardes(File dossier) {
        File[] copies = dossier.listFiles((dir, n) ->
                n.startsWith("caisse-") && n.endsWith(".zip"));
        if (copies != null && copies.length > 7) {
            Arrays.sort(copies, Comparator.comparing(File::getName));
            for (int i = 0; i < copies.length - 7; i++) copies[i].delete();
        }
    }

    /** Cree une archive complete dans le dossier (cree si besoin). */
    private File creerArchive(File dossier, String prefixe) throws Exception {
        if (dossier == null) throw new IllegalArgumentException("Aucun dossier de sauvegarde");
        if (!dossier.exists()) dossier.mkdirs();
        if (!dossier.isDirectory())
            throw new IllegalArgumentException("Dossier de sauvegarde introuvable : " + dossier);
        String base = prefixe + LocalDateTime.now().format(
                DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"));
        File cible = new File(dossier, base + ".zip");
        int suffixe = 1;
        while (cible.exists())
            cible = new File(dossier, base + "-" + (suffixe++) + ".zip");
        File tmpDb = new File(dossier, ".tmp-db-" + UUID.randomUUID() + ".db");
        File tmpZip = new File(dossier, ".tmp-" + UUID.randomUUID() + ".zip");
        try {
            // Copie coherente de la base (WAL inclus), jamais un simple
            // copier-coller du fichier pendant qu'il vit.
            try (Statement st = conn.createStatement()) {
                st.execute("VACUUM INTO '" +
                        tmpDb.getAbsolutePath().replace("'", "''") + "'");
            }
            try (FileOutputStream fos = new FileOutputStream(tmpZip);
                 ZipOutputStream zip = new ZipOutputStream(
                         new BufferedOutputStream(fos))) {
                zip.putNextEntry(new ZipEntry("caisse.db"));
                Files.copy(tmpDb.toPath(), zip);
                zip.closeEntry();
                // Photos jointes par l'admin (Choisir photo) : sans elles,
                // une restauration perdrait les images des packs/produits.
                File[] photos = dossierImages().listFiles(File::isFile);
                if (photos != null) {
                    Arrays.sort(photos, Comparator.comparing(File::getName));
                    for (File photo : photos) {
                        zip.putNextEntry(new ZipEntry("images/" + photo.getName()));
                        Files.copy(photo.toPath(), zip);
                        zip.closeEntry();
                    }
                }
                zip.putNextEntry(new ZipEntry("manifest.txt"));
                zip.write(("Caisse Shawarma +213 — sauvegarde complete\n"
                        + "Date : " + LocalDateTime.now().format(FMT) + "\n"
                        + "Contenu : caisse.db (produits, packs, prix, journal, "
                        + "stock, achats quotidiens, reglages, PIN haches) + images/ (photos jointes)\n")
                        .getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
                zip.finish();
                fos.getChannel().force(true); // sur le disque avant renommage
            }
            deplacerAtomique(tmpZip, cible);
        } finally {
            tmpDb.delete();
            tmpZip.delete();
        }
        return cible;
    }

    /** Sauvegarde complete vers un dossier donne (archive ZIP, rotation 7). */
    public File sauvegarderVers(File dossier) throws Exception {
        File f = creerArchive(dossier, "caisse-");
        rotationSauvegardes(dossier);
        setSetting("derniere_sauvegarde", LocalDateTime.now().format(FMT));
        setSetting("sauvegarde_statut", "OK — " + f.getName());
        return f;
    }

    /** Copie l'archive vers le dossier externe. Le dossier doit exister :
     *  s'il est absent (USB debranchee), on n'invente pas un chemin, on
     *  signale. Ecriture temporaire + renommage, rotation 7. */
    private File copierVersExterne(File archive, File dossier) throws Exception {
        if (!dossier.isDirectory())
            throw new IllegalArgumentException("dossier externe introuvable : " + dossier);
        File cible = new File(dossier, archive.getName());
        File tmp = new File(dossier, ".tmp-copie-" + UUID.randomUUID() + ".zip");
        try {
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                Files.copy(archive.toPath(), fos);
                fos.getChannel().force(true);
            }
            deplacerAtomique(tmp, cible);
        } finally { tmp.delete(); }
        rotationSauvegardes(dossier);
        return cible;
    }

    /** Sauvegarde manuelle ou automatique : locale TOUJOURS, externe en
     *  plus si configuree. L'externe en echec ne fait pas echouer le tout. */
    public ResultatSauvegarde sauvegarderMaintenant() throws Exception {
        ResultatSauvegarde r = new ResultatSauvegarde();
        r.locale = creerArchive(dossierSauvegardesLocales(), "caisse-");
        rotationSauvegardes(dossierSauvegardesLocales());
        String maintenant = LocalDateTime.now().format(FMT);
        setSetting("derniere_sauvegarde", maintenant);
        setSetting("derniere_sauvegarde_locale", maintenant);
        setSetting("sauvegarde_statut", "OK — locale : " + r.locale.getName());
        String externe = getSetting("dossier_sauvegarde", "");
        if (externe != null && !externe.trim().isEmpty()) {
            File dossierExt = new File(externe.trim());
            try {
                if (dossierExt.getCanonicalFile().equals(
                        dossierSauvegardesLocales().getCanonicalFile())) {
                    r.externe = r.locale;
                    setSetting("derniere_sauvegarde_externe", maintenant);
                    setSetting("sauvegarde_externe_statut",
                            "OK — même dossier que la sauvegarde locale");
                } else {
                    r.externe = copierVersExterne(r.locale, dossierExt);
                    setSetting("derniere_sauvegarde_externe", maintenant);
                    setSetting("sauvegarde_externe_statut",
                            "OK — " + r.externe.getName());
                }
            } catch (Exception e) {
                r.avertissement = "Sauvegarde locale OK, mais copie externe "
                        + "impossible (" + e.getMessage() + "). Branchez le "
                        + "disque/la cle USB : la caisse continue de fonctionner.";
                try { setSetting("sauvegarde_externe_statut",
                        "ÉCHEC — " + e.getMessage()); } catch (Exception ignored) { }
            }
        } else {
            try { setSetting("sauvegarde_externe_statut",
                    "Non configurée (optionnel) — la sauvegarde locale est active"); }
            catch (Exception ignored) { }
        }
        return r;
    }

    /** Sauvegarde automatique silencieuse, toujours active, sans aucune
     *  configuration : 1x/jour au demarrage + a chaque fermeture.
     *  Ne leve jamais d'exception (ne bloque ni vente ni fermeture). */
    public String sauvegardeAuto(boolean fermeture) {
        try {
            setSetting("sauvegarde_auto", "1"); // toujours active
            if (!fermeture) {
                String derniere = getSetting("derniere_sauvegarde_locale", "");
                File[] locales = dossierSauvegardesLocales().listFiles((dir, n) ->
                        n.startsWith("caisse-") && n.endsWith(".zip"));
                boolean dejaAujourdhui = derniere != null
                        && derniere.startsWith(LocalDate.now().toString())
                        && locales != null && locales.length > 0;
                if (dejaAujourdhui) {
                    // Locale du jour deja faite ; signaler quand meme une
                    // USB configuree mais absente, sans rien bloquer.
                    String externe = getSetting("dossier_sauvegarde", "");
                    if (externe != null && !externe.trim().isEmpty()
                            && !new File(externe.trim()).isDirectory())
                        setSetting("sauvegarde_externe_statut",
                                "ÉCHEC — dossier externe introuvable : "
                                + externe.trim() + " (branchez le disque/la cle USB)");
                    return null;
                }
            }
            ResultatSauvegarde r = sauvegarderMaintenant();
            return r.locale.getAbsolutePath();
        } catch (Exception e) {
            try { setSetting("sauvegarde_statut", "ÉCHEC — " + e.getMessage()); }
            catch (Exception ignored) { }
            return null;
        }
    }

    private void validerBaseSauvegarde(File dbFile) throws Exception {
        try (Connection test = DriverManager.getConnection(
                     "jdbc:sqlite:" + dbFile.getAbsolutePath());
             Statement st = test.createStatement()) {
            try (ResultSet rs = st.executeQuery("PRAGMA integrity_check")) {
                if (!rs.next() || !"ok".equalsIgnoreCase(rs.getString(1)))
                    throw new IllegalArgumentException(
                            "Ce fichier n'est pas une sauvegarde valide de la caisse.");
            }
            for (String table : new String[]{"produits", "ventes", "reglages", "utilisateurs"}) {
                try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
                    rs.next();
                }
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "Ce fichier n'est pas une sauvegarde valide de la caisse.");
        }
    }

    /** Restaure une sauvegarde complete (.zip : base + photos) ou une
     *  ancienne sauvegarde .db seule (photos actuelles conservees).
     *  Copie de securite complete de l'etat actuel avant remplacement,
     *  validation avant de toucher a quoi que ce soit. */
    public File restaurer(File sauvegarde) throws Exception {
        if (sauvegarde == null || !sauvegarde.isFile())
            throw new IllegalArgumentException("Fichier de sauvegarde introuvable");
        File staging = new File(dataDir, ".restauration-" + UUID.randomUUID());
        File stagingDb = new File(staging, "caisse.db");
        File stagingImages = new File(staging, "images");
        boolean archiveComplete = sauvegarde.getName().toLowerCase(Locale.ROOT)
                .endsWith(".zip");
        try {
            stagingImages.mkdirs();
            if (archiveComplete) {
                boolean dbTrouvee = false;
                try (ZipInputStream zip = new ZipInputStream(
                        new BufferedInputStream(new FileInputStream(sauvegarde)))) {
                    ZipEntry entree;
                    while ((entree = zip.getNextEntry()) != null) {
                        String nom = entree.getName().replace('\\', '/');
                        if (entree.isDirectory()) continue;
                        File cible;
                        if ("caisse.db".equals(nom)) { cible = stagingDb; dbTrouvee = true; }
                        else if (nom.startsWith("images/")
                                && nom.length() > "images/".length()
                                && !nom.substring(7).contains("/")) {
                            cible = new File(stagingImages, nom.substring(7));
                        } else if ("manifest.txt".equals(nom)) {
                            continue;
                        } else {
                            throw new IllegalArgumentException(
                                    "Ce fichier n'est pas une sauvegarde valide de la caisse.");
                        }
                        // Anti zip-slip : la cible reste dans le staging.
                        if (!cible.getCanonicalPath().startsWith(
                                staging.getCanonicalPath() + File.separator))
                            throw new IllegalArgumentException(
                                    "Ce fichier n'est pas une sauvegarde valide de la caisse.");
                        try (FileOutputStream fos = new FileOutputStream(cible)) {
                            byte[] buf = new byte[8192]; int n;
                            while ((n = zip.read(buf)) > 0) fos.write(buf, 0, n);
                            fos.getChannel().force(true);
                        }
                    }
                }
                if (!dbTrouvee)
                    throw new IllegalArgumentException(
                            "Ce fichier n'est pas une sauvegarde valide de la caisse.");
            } else {
                Files.copy(sauvegarde.toPath(), stagingDb.toPath());
            }
            validerBaseSauvegarde(stagingDb);
            // Copie de securite complete (base + photos) de l'etat actuel.
            File securite = creerArchive(dossierSauvegardesLocales(),
                    "avant-restauration-");
            conn.close();
            try {
                new File(dataDir, "caisse.db-wal").delete();
                new File(dataDir, "caisse.db-shm").delete();
                File tmpDb = new File(dataDir, ".tmp-restauration-" + UUID.randomUUID() + ".db");
                Files.copy(stagingDb.toPath(), tmpDb.toPath());
                deplacerAtomique(tmpDb, fichierDb());
                if (archiveComplete) {
                    File anciennes = new File(dataDir,
                            ".images-avant-" + UUID.randomUUID());
                    boolean avaitImages = dossierImages().isDirectory();
                    if (avaitImages)
                        Files.move(dossierImages().toPath(), anciennes.toPath());
                    try {
                        Files.move(stagingImages.toPath(), dossierImages().toPath());
                    } catch (Exception e) {
                        if (avaitImages && anciennes.exists())
                            Files.move(anciennes.toPath(), dossierImages().toPath());
                        throw e;
                    }
                    supprimerRecursif(anciennes);
                }
            } finally {
                conn = DriverManager.getConnection(
                        "jdbc:sqlite:" + fichierDb().getAbsolutePath());
                initSchema(); // migrations si ancienne sauvegarde
            }
            setSetting("sauvegarde_statut", "Restauration depuis " + sauvegarde.getName()
                    + " le " + LocalDateTime.now().format(FMT)
                    + " (sécurité : " + securite.getName() + ")");
            return securite;
        } finally {
            supprimerRecursif(staging);
        }
    }

    public void close() { try { conn.close(); } catch (Exception ignored) { } }
}
