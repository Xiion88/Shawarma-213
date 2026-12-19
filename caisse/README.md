# Caisse Shawarma +213 V2.3 — Phases 1 + 2 + fonctions caisse

Application de caisse **100 % hors ligne**, en français, pour le PC du magasin
(Windows 7, i3 5e génération, 4 Go RAM). Java 11 + JavaFX 17, base SQLite locale.
Heap plafonné à 512 Mo, pictogrammes 512 px : pensée pour rester légère.

> **Installeur (version 2.3) :** télécharger `Caisse-Shawarma-213-V2.3-21-articles.zip`
> depuis la release `caisse-v2.3` de ce dépôt, décompresser, puis lancer le Setup
> contenu dans l'archive. SHA256 du Setup 2.3 :
> `1dc0c9622ca244597ad3dc2054cf06a3a461d1ad1e47b7b0c01381020b557c91`

## Ce qui fonctionne (phases 1 + 2)

- **Vente** : 5 pages de catégories (Sandwichs & Tacos / Poutines / Box & Plats /
  Suppléments & Boissons / **Pack & Promotion**, cette dernière **vide au départ** —
  l'admin y ajoute un pack hebdomadaire ou une promotion quand il veut), 21 produits
  du menu officiel créés au premier lancement, tuiles cliquables réduites en mode
  Classique (plafond 220 px de large, 1 clic = +1), prix en bandeau orange **horizontal**
  sous la photo,
  ticket à droite (+/− par ligne, total, reçu, monnaie), validation **Entrée**,
  annulation **Échap** (avec confirmation), recherche **Ctrl+F**, catégories **Ctrl+1/2/3/4/5**.
- **Journal / historique** : toutes les ventes, filtre par dates (jour / 7 jours / 30 jours),
  détail d'un ticket au clic, totaux et chiffre d'affaires, annulation admin tracée
  (jamais de suppression silencieuse), bouton réimprimer.
- **Produits (admin)** : ajouter un produit oublié (nom, prix, catégorie parmi les
  5 pages en pastilles visibles, **composition / description libre** multi-ligne,
  photo optionnelle, actif/inactif), modifier un prix, désactiver — sans toucher
  au code. **Pack** : contenu mélangé en texte libre avec quantités
  (ex. « 2× Sandwich shawarma + 1 Plat Arabia + 2 Boissons + Sauce toumia »)
  vendu comme **une seule ligne à un prix unique fixé par l'admin** — jamais la
  somme des prix des composants. Composition affichée sur la tuile, le ticket,
  le détail journal et le ticket imprimé ; recette stock optionnelle comme les
  autres produits. Aucune planification/expiration automatique des promotions.
- **Réglages** : thème unique **Verre iOS (liquide)** — fond « eau » dégradé et
  panneaux en verre dépoli façon iOS, simulés en CSS JavaFX sans vrai flou
  d'arrière-plan (les anciens thèmes ont été supprimés, plus de sélecteur de
  thème ; une ancienne valeur stockée est normalisée automatiquement),
  PIN activable/désactivable
  (désactivé par défaut, PIN haché salé), mode Tactile optionnel, impression activable
  (désactivée par défaut, aucun papier pour l'instant), largeur du rouleau 58/80/100 mm.
  Impression du ticket client uniquement, toujours optionnelle et jamais
  bloquante : imprimante absente/sans papier = la vente continue normalement.
  (Le ticket cuisine + numéro de commande, essayés le 2026-12-19, ont été
  retirés le jour même à la demande du propriétaire : pas d'imprimante/tiroir
  disponible pour l'instant.)
- **Calculatrice** dans la barre latérale, **horloge/date** (heure d'Algérie) toujours visibles,
  logo du magasin en en-tête et sur l'écran PIN.
- **Données** : `%ProgramData%\Shawarma213\Caisse\caisse.db` sous Windows
  (`~/.shawarma213-caisse` ailleurs) — conservées après désinstallation.

- **Stock** : ingrédients (12 noms courants créés à 0 au premier lancement : poulet
  shawarma, crispy, frites, riz, salade, sauces, tortilla, pain, canettes, boissons,
  fromage), ajout/modification, mouvements entrée/sortie/ajustement avec motif et
  utilisateur, alertes stock bas (ligne surlignée + badge « Stock (n) »
  dans la barre latérale),
  recettes optionnelles par produit : déduction automatique des ingrédients à chaque
  vente, sans jamais bloquer une vente si le stock est bas ou négatif.
- **Achats** (dans Stock : **Stock | Achats du jour | Historique** | Mouvements |
  Recettes) : **vide au départ**, aucun achat pré-rempli. Saisie rapide du jour :
  date, article en texte libre, catégorie (Ingrédients / Boissons / Emballage /
  Autre), quantité + unité, prix unitaire, total automatique, fournisseur et note
  optionnels. Deux modes explicites : **Dépense seulement** (gaz, légumes, aucun
  stock fictif) ou **Au stock** (ingrédient choisi : quantité + coût unitaire en
  moyenne pondérée mis à jour). Liste du jour avec total, modification/suppression
  admin (vendeur PIN actif en lecture seule ; suppression d'un achat stock déjà
  consommé refusée avec explication, jamais de stock négatif silencieux),
  historique filtrable par période + recherche avec totaux jour / 7 jours / mois.
  **Bilan Ventes − Achats** affiché dans Achats du jour, Historique et Rapports
  (différence signée verte/rouge — pas un bénéfice net). Journée clôturée (Z) :
  achats du jour verrouillés comme les ventes. Anciens achats fournisseurs
  migrés sans perte dans la même table.
- **Rapports** : période jour/semaine/mois ou dates libres, chiffre d'affaires, tickets,
  ticket moyen, meilleures ventes, ventes par catégorie et par vendeur (barres),
  marge brute **estimée** via les recettes avec % de couverture du CA,
  **Achats (dépenses)** et **Ventes − Achats** de la période en lignes séparées
  (jamais déduits une deuxième fois de la marge),
  comparaison aujourd'hui/hier et 7 jours / 7 jours précédents.
- **Sauvegarde** (Réglages) : **automatique toujours active, sans aucune
  configuration** — 1×/jour + à la fermeture, 7 copies conservées, dans
  `<données>/sauvegardes` (Windows : `C:\ProgramData\Shawarma213\Caisse\sauvegardes`,
  conservé après désinstallation/mise à jour). Archive ZIP complète et atomique
  (temporaire puis renommage) : base cohérente via `VACUUM INTO` (produits,
  packs/compositions, prix, journal, stock, réglages, PIN hachés) **+ photos
  jointes** (`images/`). Copie externe optionnelle vers 2e disque / clé USB
  (7 copies) : USB absente = avertissement clair dans Réglages, jamais
  bloquant, la locale est faite. « Sauvegarder maintenant » marche sans USB.
  Restauration `.zip` (base + photos) ou ancienne `.db`, avec confirmation,
  validation et copie de sécurité complète de l'état actuel.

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

## Fonctions caisse (2026-12-19)

- **Remise sur ticket** : bouton « Remise % / DA » (pourcentage ou montant),
  affichée sur le ticket, total recalculé, enregistrée dans la vente
  (colonne Remise + détail au journal), comptée dans les rapports et la clôture.
- **Ticket en attente** : « Mettre en attente » puis « En attente (n) » pour
  rappeler (heure + total affichés) ou supprimer. Plusieurs tickets possibles,
  persistés en base : ils survivent à un redémarrage.
- **Fond de caisse** : saisie du fond du matin dans Réglages (F12) ou à la clôture.
- **Clôture de journée (Z)** : bouton dans Journal (F2) et Rapports (F5).
  Récap : tickets valides, CA net, remises, annulations, fond, espèces attendues
  (= fond + CA net, remises déjà déduites, pas de double comptage). Enregistrée
  en base (table `clotures`), historique consultable, réimpression du Z si
  l'impression est activée. Jour clôturé non modifiable : annulation d'une vente
  du jour refusée avec message, nouvelle vente du jour refusée aussi.
- Migration base existante sans perte : colonnes `remise`/`remise_detail` et
  tables `clotures`, `tickets_attente`, `lignes_attente` créées si absentes.

## Raccourcis clavier (sans souris)

| Touche | Action |
|---|---|
| ← → ↑ ↓ | Déplacer la sélection (tuile surlignée, bordure épaisse) dans la grille 4 colonnes, avec boucle sur les bords |
| **Tab** / **Shift+Tab** | Tuile suivante / précédente, en boucle (depuis la recherche ou le montant reçu, Tab ramène sur les produits) |
| **Espace** | Ajouter 1 du produit sélectionné au ticket |
| **+** (clavier ou pavé numérique) | Ajouter 1 du produit sélectionné au ticket |
| **−** (clavier ou pavé numérique) | Retirer 1 du produit sélectionné (ligne supprimée à 0) |
| Ctrl+1 / Ctrl+2 / Ctrl+3 / Ctrl+4 / Ctrl+5 | Catégories : Sandwichs & Tacos / Poutines / Box & Plats / Suppléments & Boissons / Pack & Promotion |
| PageDown / PageUp | Catégorie suivante / précédente, en boucle |
| Ctrl+F | Recherche produit |
| lettre (hors champ de saisie) | Démarrer la recherche avec cette lettre |
| Échap pendant une recherche | Effacer la recherche et revenir aux tuiles (sans annuler le ticket) |
| Ctrl+Z | Annuler le dernier ajout au ticket (répéter pour remonter les ajouts) |
| **F6** | Champ « Reçu » (montant reçu, contenu sélectionné) |
| **F7** | Remise % / DA |
| **F8** | Ticket en cours : le mettre en attente ; ticket vide : ouvrir la liste des tickets en attente |
| Entrée | Valider la vente |
| Échap | Annuler la commande (avec confirmation) |
| **F1** | Vente |
| **F2** | Journal |
| **F3** | Produits |
| **F4** | Stock |
| **F5** | Rapport |
| **F9** | Calculatrice (ouvrir / fermer) |
| **F12** | Réglages / Paramètres |

Dans l'interface, aucun numéro de touche n'est affiché : chaque destination a sa propre icône (barre latérale, catégories, panneau ticket), et le raccourci reste actif, rappelé en infobulle au survol. Sur l'écran de
vente, le focus clavier est sur la tuile sélectionnée (à l'arrivée et au
changement de catégorie) : flèches, Tab et Espace marchent immédiatement.
Dans un champ de saisie (recherche, montant reçu), les flèches et Espace
gardent leur comportement normal de saisie, et **Tab** fait sortir du champ
vers les tuiles. Sur les autres écrans, Tab suit l'ordre natif des contrôles.
Le panneau ticket a aussi trois boutons espèces rapides **+ 500 / + 1000 / + 2000**
**cumulatifs** : chaque appui ajoute au montant reçu (ex. total 3600 DA, le client
donne 4000 DA : appuyer deux fois sur + 2000 ; mélanges possibles,
2000 + 1000 + 500 = 3500). Taper le reçu à la main remplace la valeur comme
avant, et l'appui suivant ajoute à la valeur tapée.
sous le champ Reçu : un clic remplit le reçu et la monnaie se recalcule.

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

## Migration catégories (2026-12-19)
Base existante en 3 catégories : au premier lancement de la nouvelle version, les
produits sont reclassés une seule fois (suppléments 2→3, Box/Plats 1→2, Poutines
restent en 1), flag `categories_v2` posé ensuite. Base fraîche : seed direct en
4 catégories, aucune migration.

## Polish visuel vente (2026-12-19, non publié)
Icônes destinations/catégories/ticket refaites en **squircle iOS** (coins
continus, dégradé vertical par destination, reflet supérieur, glyphe blanc
avec ombre douce, PNG 192px via `generate-icons.py`). Catalogue produits
plus compact et professionnel : cartes ~172px à 1280×800 (plafond 205px),
photo aux coins arrondis, pastille prix horizontale, nom sur 2 lignes,
grille centrée avec air autour. Capture : `screenshot-vente-pro.png`.
Sélection harmonisée (2026-12-19) : anneau tuile de 2,5px réservé dans
tous les états (aucun décalage), rayon 23 concentrique avec la photo
(rayon 14 + retrait 9), dégradé orange de la pastille prix et halo doux ;
bordures 2px réservées aussi sur sidebar/catégories/champs, lignes de
tableau et onglets sélectionnés dans le même dégradé.
Capture : `screenshot-vente-select.png`.
Icône Windows refaite en **style iOS 3D** (2026-12-19, non publié) via
`generate-app-icon.py` : squircle transparent, verre émeraude, broche et
flammes en dégradé avec reflets/ombre, pastille orange « +213 », aucun
petit texte. Master `packaging/caisse-icon-1024.png`, `packaging/caisse.ico`
16/24/32/48/64/128/256, aperçu `packaging/apercu-icone-windows.png`,
icône de fenêtre sur `images/caisse-icon.png`.
Bouton **Info** (i dans un cercle, icône squircle bleue `icons/info.png`)
en bas de la barre latérale, sous Réglages : ouvre la fenêtre
« Informations » (verre iOS, icône de l'application) avec le créateur
Ouadah Bensalah Nassim, +213779111021, Xiion@icloud.com, OUED RHIOU,
MUSE AI. Échap ou « Fermer » pour sortir, focus rendu au bouton Info.
Captures : `screenshot-vente-info.png`, `screenshot-info.png`.
Icône de l'interface : l'en-tête (44px) et l'écran PIN (190px) affichent
désormais la nouvelle icône iOS 3D `images/caisse-icon.png` (coins
transparents), plus l'ancien logo brut. Capture : `screenshot-vente-icone.png`.
Formulaire produit : la catégorie se choisit par **4 pastilles visibles**
(icône + nom : Sandwichs & Tacos, Poutines, Box & Plats, Suppléments &
Boissons), flèches du clavier pour déplacer le choix ; l'index stocké est
exactement celui des pages de vente. Capture : `screenshot-ajout-produit.png`.
Modification des prix existants (2026-12-19, non publié) : depuis
**Produits uniquement** (jamais depuis la vente), l'administrateur
sélectionne un produit déjà existant, voit son prix actuel dans le champ
**Prix (DA)** (pas rapide −50/+50 DA), puis **Enregistrer le prix**.
Validation : entier strictement supérieur à 0 DA. Le nouveau prix
s'applique immédiatement aux prochaines ventes ; les ventes déjà
enregistrées gardent leur ancien prix (journal/rapports/clôtures
inchangés). PIN actif + vendeur : Produits en lecture seule et Réglages
réservés à l'administrateur ; PIN désactivé : accès admin direct.
Capture : `screenshot-modifier-prix.png`.
Police par défaut façon iPhone (2026-12-19, non publié) : SF Pro d'Apple
n'étant pas redistribuable, l'application embarque **Inter** (SIL Open
Font License 1.1, `src/main/resources/fonts/LICENSE-Inter.txt`), très
proche de SF Pro, en sous-ensemble latin léger (Regular, SemiBold, Bold,
~60 Ko chacune, chargées par `Main.loadFonts()` avant la première
scène). Appliquée par défaut à **toute** l'écriture : en-tête, barre
latérale, catégories, tuiles et prix, ticket, recherche, champs,
tableaux, dialogues (y compris les Alert, qui reçoivent maintenant le
CSS de la scène), calculatrice, écran PIN, tooltips et popups.
Titres/boutons en SemiBold façon iOS, gros montants en Bold. Replis si
la police manque : Segoe UI, Helvetica Neue, Roboto, sans-serif.
Seule exception : le ticket imprimé reste en police monospace AWT pour
l'alignement des colonnes sur papier thermique.
Captures : `screenshot-vente-police-ios.png`,
`screenshot-produits-police-ios.png`.
