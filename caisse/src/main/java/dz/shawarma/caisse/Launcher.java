package dz.shawarma.caisse;

/** Point d'entree : evite le lanceur JavaFX quand on lance depuis le classpath,
 *  et permet --selftest sans ecran. */
public final class Launcher {
    public static void main(String[] args) throws Exception {
        Main.main(args);
    }
}
