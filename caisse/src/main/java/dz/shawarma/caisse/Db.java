package dz.shawarma.caisse;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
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
    public static final String[] CATEGORIES = {
        "Sandwichs & Tacos", "Poutines", "Box & Plats", "Suppléments & Boissons"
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
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA journal_mode=WAL");
            st.execute("PRAGMA foreign_keys=ON");
            st.execute("CREATE TABLE IF NOT EXISTS produits(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "nom TEXT NOT NULL, prix INTEGER NOT NULL, categorie INTEGER NOT NULL," +
                "image TEXT, actif INTEGER NOT NULL DEFAULT 1, ordre INTEGER NOT NULL DEFAULT 0)");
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
            st.execute("CREATE TABLE IF NOT EXISTS achats(id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "date_heure TEXT NOT NULL, fournisseur TEXT, ingredient_id INTEGER NOT NULL REFERENCES ingredients(id)," +
                "quantite REAL NOT NULL, cout_total REAL NOT NULL)");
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
        }
        seedIfEmpty();
        migrerCategoriesV2();
        seedIngredients();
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
        setSetting("theme", "vert-orange");
        setSetting("pin_actif", "0");
        setSetting("impression_active", "0");
        setSetting("largeur_rouleau", "80");
        setSetting("mode_tactile", "0");
        setSetting("categories_v2", "1"); // base fraiche : deja en 4 categories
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
        public int id, prix, categorie, ordre; public String nom, image; public boolean actif;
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
                out.add(p);
            }
        }
        return out;
    }
    public int ajouterProduit(String nom, int prix, int categorie, String image, boolean actif) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO produits(nom,prix,categorie,image,actif,ordre) VALUES(?,?,?,?,?," +
                "(SELECT COALESCE(MAX(ordre),0)+1 FROM produits))", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, nom); ps.setInt(2, prix); ps.setInt(3, categorie);
            ps.setString(4, image); ps.setInt(5, actif ? 1 : 0); ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { return rs.next() ? rs.getInt(1) : -1; }
        }
    }
    public void modifierProduit(int id, String nom, int prix, int categorie, String image, boolean actif) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE produits SET nom=?,prix=?,categorie=?,image=?,actif=? WHERE id=?")) {
            ps.setString(1, nom); ps.setInt(2, prix); ps.setInt(3, categorie);
            ps.setString(4, image); ps.setInt(5, actif ? 1 : 0); ps.setInt(6, id);
            ps.executeUpdate();
        }
    }

    // ---------- Ventes ----------
    public static final class Ligne {
        public String produit; public int prix, quantite, produitId;
        public Ligne(String p, int pr, int q) { produit = p; prix = pr; quantite = q; }
        public Ligne(int produitId, String p, int pr, int q) {
            this.produitId = produitId; produit = p; prix = pr; quantite = q;
        }
        public int sousTotal() { return prix * quantite; }
    }
    public static final class Vente {
        public int id, total, recu, monnaie, remise; public String dateHeure, vendeur, remiseDetail; public boolean annulee;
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
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO ventes(date_heure,vendeur,total,recu,monnaie,remise,remise_detail) VALUES(?,?,?,?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, LocalDateTime.now().format(FMT));
                ps.setString(2, vendeur); ps.setInt(3, total);
                ps.setInt(4, recu); ps.setInt(5, Math.max(0, recu - total));
                ps.setInt(6, remise); ps.setString(7, remiseDetail);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) { id = rs.next() ? rs.getInt(1) : -1; }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO lignes_vente(vente_id,produit,prix,quantite,produit_id) VALUES(?,?,?,?,?)")) {
                for (Ligne l : lignes) {
                    ps.setInt(1, id); ps.setString(2, l.produit);
                    ps.setInt(3, l.prix); ps.setInt(4, l.quantite);
                    if (l.produitId > 0) ps.setInt(5, l.produitId); else ps.setNull(5, Types.INTEGER);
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
                while (rs.next()) {
                    Vente v = new Vente();
                    v.id = rs.getInt("id"); v.dateHeure = rs.getString("date_heure");
                    v.vendeur = rs.getString("vendeur"); v.total = rs.getInt("total");
                    v.recu = rs.getInt("recu"); v.monnaie = rs.getInt("monnaie");
                    v.annulee = rs.getInt("annulee") == 1;
                    v.remise = rs.getInt("remise"); v.remiseDetail = rs.getString("remise_detail");
                    out.add(v);
                }
            }
        }
        for (Vente v : out) v.lignes = lignes(v.id);
        return out;
    }
    public List<Ligne> lignes(int venteId) throws Exception {
        List<Ligne> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT * FROM lignes_vente WHERE vente_id=? ORDER BY id")) {
            ps.setInt(1, venteId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new Ligne(rs.getInt("produit_id"), rs.getString("produit"),
                        rs.getInt("prix"), rs.getInt("quantite")));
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
        public int id, tickets, ca, annulations, remises, fond, especesAttendues;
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
        c.especesAttendues = c.fond + c.ca;
        return c;
    }
    public Cloture cloturerJournee(LocalDate jour, int fond, String utilisateur) throws Exception {
        if (estCloture(jour))
            throw new IllegalStateException("La journée du " + jour + " est déjà clôturée.");
        Cloture c = recapJour(jour, fond);
        c.dateHeure = LocalDateTime.now().format(FMT); c.utilisateur = utilisateur;
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO clotures(date,date_heure,tickets,ca,annulations,remises,fond,especes_attendues,utilisateur)" +
                " VALUES(?,?,?,?,?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, c.date); ps.setString(2, c.dateHeure); ps.setInt(3, c.tickets);
            ps.setInt(4, c.ca); ps.setInt(5, c.annulations); ps.setInt(6, c.remises);
            ps.setInt(7, c.fond); ps.setInt(8, c.especesAttendues); ps.setString(9, utilisateur);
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
                    "INSERT INTO lignes_attente(ticket_id,produit,prix,quantite,produit_id) VALUES(?,?,?,?,?)")) {
                for (Ligne l : lignes) {
                    ps.setInt(1, id); ps.setString(2, l.produit); ps.setInt(3, l.prix); ps.setInt(4, l.quantite);
                    if (l.produitId > 0) ps.setInt(5, l.produitId); else ps.setNull(5, Types.INTEGER);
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
                            rs.getString("produit"), rs.getInt("prix"), rs.getInt("quantite")));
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
    /** Achat fournisseur : stock +, cout unitaire = moyenne ponderee. */
    public void achat(String fournisseur, int ingredientId, double quantite, double coutTotal, String utilisateur) throws Exception {
        if (quantite <= 0) throw new IllegalArgumentException("Quantité d'achat invalide");
        Ingredient i = ingredient(ingredientId);
        if (i == null) throw new IllegalArgumentException("Ingrédient introuvable");
        double nouveauCout = (i.quantite > 0 && i.coutUnitaire > 0)
                ? (i.quantite * i.coutUnitaire + coutTotal) / (i.quantite + quantite)
                : coutTotal / quantite;
        boolean old = conn.getAutoCommit(); conn.setAutoCommit(false);
        try {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO achats(date_heure,fournisseur,ingredient_id,quantite,cout_total) VALUES(?,?,?,?,?)")) {
                ps.setString(1, LocalDateTime.now().format(FMT)); ps.setString(2, fournisseur);
                ps.setInt(3, ingredientId); ps.setDouble(4, quantite); ps.setDouble(5, coutTotal);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE ingredients SET quantite=?, cout_unitaire=? WHERE id=?")) {
                ps.setDouble(1, i.quantite + quantite); ps.setDouble(2, nouveauCout);
                ps.setInt(3, ingredientId); ps.executeUpdate();
            }
            insererMouvement(ingredientId, "entree", quantite,
                    "Achat" + (fournisseur == null || fournisseur.isEmpty() ? "" : " — " + fournisseur), utilisateur);
            conn.commit();
        } catch (Exception e) { conn.rollback(); throw e; }
        finally { conn.setAutoCommit(old); }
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
    public File fichierDb() { return new File(dataDir, "caisse.db"); }
    /** Copie coherente via VACUUM INTO, rotation : 7 copies conservees. Retourne le fichier cree. */
    public File sauvegarderVers(File dossier) throws Exception {
        if (dossier == null) throw new IllegalArgumentException("Aucun dossier de sauvegarde configuré");
        if (!dossier.exists()) dossier.mkdirs();
        if (!dossier.isDirectory()) throw new IllegalArgumentException("Dossier de sauvegarde introuvable : " + dossier);
        String nom = "caisse-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".db";
        File cible = new File(dossier, nom);
        int suffixe = 1;
        while (cible.exists()) cible = new File(dossier, nom.replace(".db", "-" + (suffixe++) + ".db"));
        try (Statement st = conn.createStatement()) {
            st.execute("VACUUM INTO '" + cible.getAbsolutePath().replace("'", "''") + "'");
        }
        // Rotation : garder les 7 plus recentes
        File[] copies = dossier.listFiles((dir, n) -> n.startsWith("caisse-") && n.endsWith(".db"));
        if (copies != null && copies.length > 7) {
            Arrays.sort(copies, Comparator.comparing(File::getName));
            for (int i = 0; i < copies.length - 7; i++) copies[i].delete();
        }
        setSetting("derniere_sauvegarde", LocalDateTime.now().format(FMT));
        setSetting("sauvegarde_statut", "OK — " + cible.getName());
        return cible;
    }
    /** Sauvegarde automatique silencieuse : ne leve jamais d'exception (ne bloque pas la caisse). */
    public String sauvegardeAuto(boolean fermeture) {
        try {
            if ("0".equals(getSetting("sauvegarde_auto", "1"))) return null; // activee par defaut si dossier configure
            String dossier = getSetting("dossier_sauvegarde", "");
            if (dossier == null || dossier.isEmpty()) return null;
            if (!fermeture) { // quotidienne : une seule par jour au demarrage
                String derniere = getSetting("derniere_sauvegarde", "");
                if (derniere != null && derniere.startsWith(LocalDate.now().toString())) return null;
            }
            File f = sauvegarderVers(new File(dossier));
            return f.getAbsolutePath();
        } catch (Exception e) {
            try { setSetting("sauvegarde_statut", "ÉCHEC — " + e.getMessage()); } catch (Exception ignored) { }
            return null;
        }
    }
    /** Restaure une sauvegarde : copie de securite de la base actuelle, puis remplacement + reouverture. */
    public File restaurer(File sauvegarde) throws Exception {
        if (sauvegarde == null || !sauvegarde.isFile())
            throw new IllegalArgumentException("Fichier de sauvegarde introuvable");
        // Verifier que c'est bien une base caisse
        try (Connection test = DriverManager.getConnection("jdbc:sqlite:" + sauvegarde.getAbsolutePath());
             Statement st = test.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM produits")) {
            rs.next();
        } catch (Exception e) {
            throw new IllegalArgumentException("Ce fichier n'est pas une sauvegarde valide de la caisse.");
        }
        File securite = new File(dataDir, "avant-restauration-" +
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".db");
        try (Statement st = conn.createStatement()) {
            st.execute("VACUUM INTO '" + securite.getAbsolutePath().replace("'", "''") + "'");
        }
        conn.close();
        new File(dataDir, "caisse.db-wal").delete();
        new File(dataDir, "caisse.db-shm").delete();
        Files.copy(sauvegarde.toPath(), fichierDb().toPath(), StandardCopyOption.REPLACE_EXISTING);
        conn = DriverManager.getConnection("jdbc:sqlite:" + fichierDb().getAbsolutePath());
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA journal_mode=WAL");
            st.execute("PRAGMA foreign_keys=ON");
        }
        setSetting("sauvegarde_statut", "Restauration depuis " + sauvegarde.getName() +
                " le " + LocalDateTime.now().format(FMT));
        return securite;
    }

    public void close() { try { conn.close(); } catch (Exception ignored) { } }
}
