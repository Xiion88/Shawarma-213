# Caisse Shawarma +213 V2 — Phases 1 + 2

Application de caisse **100 % hors ligne**, en français, pour le PC du magasin
(Windows 7, i3 5e génération, 4 Go RAM). Java 11 + JavaFX 17, base SQLite locale.
Heap plafonné à 512 Mo, pictogrammes 512 px : pensée pour rester légère.

> **⚠️ Installeur :** le fichier `Caisse-Shawarma-213-Setup.exe` de cette version
> (21 articles) n'est **pas** dans ce dépôt GitHub (l'outil d'envoi n'accepte pas
> les binaires). Il est livré en ZIP dans la conversation Muse. Ne pas utiliser
> l'ancien Setup de la release du matin : ce n'est pas cette version.
> SHA256 du Setup V2 : `06c10c1745fe31a6d20d8fea3675636e25cadf9780a22484f7211f6702cabf05`

## Ce qui fonctionne (phases 1 + 2)

- **Vente** : 3 pages de catégories (Sandwichs & Tacos / Poutines, Box & Plats /
  Suppléments & Boissons), 21 produits du menu officiel créés au premier lancement,
  tuiles cliquables (1 clic = +1), prix en bandeau orange **horizontal** sous la photo,
  ticket à droite (+/− par ligne, total, reçu, monnaie), validation **Entrée**,
  annulation **Échap** (avec confirmation), recherche **Ctrl+F**, catégories **Ctrl+1/2/3**.
- **Journal / historique** : toutes les ventes, filtre par dates (jour / 7 jours / 30 jours),
  détail d'un ticket au clic, totaux et chiffre d'affaires, annulation admin tracée
  (jamais de suppression silencieuse), bouton réimprimer.
- **Produits (admin)** : ajouter un produit oublié (nom, prix, catégorie, photo optionnelle,
  actif/inactif), modifier un prix, désactiver — sans toucher au code.
- **Réglages** : thème Vert/Orange (défaut) ou Noir & Or, PIN activable/désactivable
  (désactivé par défaut, PIN haché salé), mode Tactile optionnel, impression activable
  (désactivée par défaut, aucun papier pour l'instant), largeur du rouleau 58/80/100 mm.
- **Calculatrice** dans la barre latérale, **horloge/date** (heure d'Algérie) toujours visibles,
  logo du magasin en en-tête et sur l'écran PIN.
- **Données** : `%ProgramData%\Shawarma213\Caisse\caisse.db` sous Windows
  (`~/.shawarma213-caisse` ailleurs) — conservées après désinstallation.

- **Stock** : ingrédients (12 noms courants créés à 0 au premier lancement : poulet
  shawarma, crispy, frites, riz, salade, sauces, tortilla, pain, canettes, boissons,
  fromage), ajout/modification, mouvements entrée/sortie/ajustement avec motif et
  utilisateur, achats fournisseurs (stock + coût unitaire en moyenne pondérée),
  alertes stock bas (ligne surlignée + badge « Stock (n) » dans la barre latérale),
  recettes optionnelles par produit : déduction automatique des ingrédients à chaque
  vente, sans jamais bloquer une vente si le stock est bas ou négatif.
- **Rapports** : période jour/semaine/mois ou dates libres, chiffre d'affaires, tickets,
  ticket moyen, meilleures ventes, ventes par catégorie et par vendeur (barres),
  marge brute **estimée** via les recettes avec % de couverture du CA,
  comparaison aujourd'hui/hier et 7 jours / 7 jours précédents.
- **Sauvegarde** (Réglages) : dossier au choix (2e disque / clé USB), automatique
  1×/jour + à la fermeture (7 copies conservées, rotation), « Sauvegarder maintenant »,
  restauration avec confirmation et copie de sécurité de la base actuelle.
  Copie cohérente via `VACUUM INTO` ; un dossier absent n'empêche jamais de vendre.

## Reste à faire

Impression réelle Xprinter XP-470B (quand le papier sera là),
installeur Windows final testé sur le PC du magasin.

## Compiler et lancer (Linux/macOS, pour développement)

Prérequis : JDK 11 et SDK OpenJFX 17 (aucun outil de build requis).

```bash
export JAVA_HOME=/chemin/jdk-11
export JAVAFX_HOME=/chemin/javafx-sdk-17
./build.sh        # produit dist/caisse.jar
./run.sh          # lance l'application
./run.sh --selftest /tmp/test-caisse   # test sans interface : menu, vente, stock, recette, rapport, sauvegarde/restauration
```

Le pilote SQLite est dans `lib/sqlite-jdbc.jar` (org.xerial, licence Apache 2.0).

## Installeur Windows universel 32/64 bits

Sur un PC Windows avec JDK 11, OpenJFX 17 et Inno Setup 6 :

1. Préparer les runtimes embarqués (une seule fois) :
   - `packaging\runtime64\` : image `jlink` JDK 11 x64 incluant les modules JavaFX 17
     (`jlink --module-path <jdk>\jmods;<javafx>\lib --add-modules java.base,java.sql,java.desktop,javafx.controls --output packaging\runtime64`)
   - `packaging\runtime32\` : JDK 11 x86 « Full » avec JavaFX intégré
     (type Liberica Full / Zulu FX — le SDK OpenJFX 17 Windows standard est x64,
     source 32 bits à vérifier et tester avant livraison).
2. Lancer `packaging\build-windows.bat` : compile, crée `dist\caisse.jar`,
   puis génère `packaging\Output\Caisse-Shawarma-213-Setup.exe`.
3. L'installeur détecte l'architecture de Windows et installe le bon runtime,
   crée les raccourcis (Bureau + menu Démarrer) et le désinstalleur.
   Il ne touche jamais `%ProgramData%\Shawarma213\Caisse` : les données survivent
   à la désinstallation et aux mises à jour.

**À faire sur une machine Windows** : produire les deux runtimes, compiler
l'installeur avec Inno Setup, tester installation / désinstallation sur Windows 7
(32 et 64 bits) et vérifier que les données sont conservées.

## Installeur construit depuis Linux (2026-12-18)

`../Caisse-Shawarma-213-Setup.exe` (83 Mo) a été produit sans PC Windows :
runtimes cross-buildés avec `jlink` (Linux) sur les jmods Windows — 64 bits :
Temurin JDK 11 Windows x64 + OpenJFX 17 Windows x64 ; 32 bits : Liberica
JDK 11 Full Windows i586 (JavaFX intégré) — puis empaquetés avec NSIS
(`packaging/installer.nsi`, makensis Linux). L'installeur détecte
l'architecture, installe le bon runtime, crée raccourcis + désinstalleur et
ne touche jamais `%ProgramData%\Shawarma213\Caisse`.
Reste à tester l'installation et le lancement sur un vrai Windows 7 32/64 bits.
