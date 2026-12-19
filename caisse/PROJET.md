# Caisse Shawarma +213 V2 — Cahier des charges reçu le 2026-12-18

## Environnement
- PC i5, 8 Go RAM, Windows 7 / 10
- **Correction du 2026-12-18 : le PC réel est un i3 5e génération avec 4 Go RAM seulement** (machine moyenne). Budget performance : application légère, heap Java plafonné (~512 Mo), pictogrammes optimisés 512 px JPEG (20 images = 875 Ko au lieu de 13 Mo en PNG, dossier `pictogrammes-optimises/`), pas d'animations lourdes ni d'ombres coûteuses, SQLite, un seul écran à la fois. JavaFX reste adapté à une caisse sur cette machine. Améliorations matérielles conseillées par ordre : SSD d'abord, puis passage à 8 Go RAM si possible ; pas besoin de changer de PC.
- Application Java (JavaFX), vrai installeur (pas portable)
- Langue : française — 100 % hors ligne
- Deux interfaces commutables : Tactile (grands boutons) et Classique (souris + clavier, recherche Ctrl+F)
- **Correction du 2026-12-18 : l'appareil de travail n'est PAS tactile, c'est un PC ordinaire (souris + clavier).** L'interface **Classique est donc l'interface principale** : grille 5×4 compacte des 20 articles, clic pour ajouter, recherche Ctrl+F, raccourcis clavier (Entrée = valider), ticket à droite. Maquette livrée : `maquette-classique.png` (1920×1080). Décision du 2026-12-18 : le mode Tactile est **conservé comme option dans les paramètres** (grandes tuiles), désactivé par défaut ; Classique au démarrage.

## Comptes
- 1 administrateur + 4 vendeurs, code PIN modifiable pour chacun
- L'admin gère utilisateurs, prix et paramètres

## Affichage
- Heure et date numériques toujours visibles en haut (heure d'Algérie)

## Vente
- Menu de 20 articles avec pictogrammes illustrés ; prix (DA) dans un bandeau vertical orange sur chaque tuile
- Boutons + et − pour les quantités
- Ticket en cours : total, montant reçu, monnaie à rendre
- Calculatrice intégrée via icône latérale
- Journal des ventes du jour

## Prix (DA) — vérifiés identiques au menu SHAWARMA +213 livré
| Article | Prix |
|---|---:|
| Sandwich Shawarma | 350 |
| Sandwich Shawarma Double | 450 |
| Box Sandwich Shawarma | 550 |
| Tacos Shawarma | 550 |
| Tacos M | 500 |
| Chees Crispy Normal | 450 |
| Chees Double | 650 |
| Box Kentucky 4 pièces | 500 |
| Box Kentucky 8 pièces | 900 |
| Box Crispy | 600 |
| Plat Shawarma Arabia | 600 |
| Plat Shawarma Moyenne | 1000 |
| Plat Mixte | 700 |
| Plat Moyenne | 1100 |
| Plat Grand | 1500 |
| Supplément salade | 100 |
| Supplément frites | 150 |
| Supplément sauce Toumia | 50 |
| Canettes | 100 |
| Boissons 1L | 150 |

## Gestion
- Stock : entrées, sorties, ajustements avec motif
- Achats fournisseurs : réception, quantité, coût
- Recettes optionnelles reliant plats et ingrédients
- Alertes stock bas
- Rapports : chiffre d'affaires, marge brute estimée, meilleures ventes, comparaison de journées

## Sauvegarde
- **Automatique toujours active, sans configuration** (renforcée 2026-12-19,
  « المهم التطبيق يدير سوفقارد باش ما يروحوش صوالحه ») : 1 copie/jour + à la
  fermeture, 7 conservées, locale dans `<données>/sauvegardes`
  (Windows `C:\ProgramData\Shawarma213\Caisse\sauvegardes`). Avant : sans
  dossier externe choisi, aucune sauvegarde n'était faite et les photos
  jointes n'étaient pas incluses — corrigé.
- Archive ZIP complète et atomique : base `VACUUM INTO` + photos jointes ;
  copie externe optionnelle 2e disque/USB (7 copies), USB absente =
  avertissement non bloquant, locale toujours faite
- Export / restauration manuels (`.zip` base+photos ou ancienne `.db`),
  validation + copie de sécurité complète avant restauration
- Données conservées même après désinstallation (dossier de données séparé du dossier d'installation)

## Design
- Identité Shawarma +213 : vert foncé, orange feu, logo flamme +213 « ORIGINAL TASTE »
- Interface moderne exploitant un PC puissant
- Muse : direction visuelle + pictogrammes des 20 articles
- Style des pictogrammes : kindmops a refusé le style dessin plat (exemple du 2026-12-18) et demandé plus réaliste ; exemple réaliste livré et validé par kindmops le 2026-12-18, puis les 20 pictogrammes réalistes terminés le même jour : photos individuelles dans `pictogrammes-realiste/` (01–20), planche complète `pictogrammes-20-realiste.png`, archive `pictogrammes-20-realiste.zip`. Photos studio sur fond vert foncé, tuiles vertes, bandeau prix orange vertical, noms et prix vérifiés un par un.

## Précisions du 2026-12-18 (kindmops, code en pause)
- **Ne pas commencer le code pour le moment** — kindmops reviendra avec la suite.
- **Produits extensibles** : l'admin peut ajouter de nouveaux produits qui ne sont pas dans le menu actuel (nom, prix, catégorie, photo/pictogramme, actif/inactif) depuis l'application, sans modifier le code ; la grille s'adapte (défilement/pagination au-delà de 20).
- **100 % hors ligne, confirmé** : le PC de travail n'a pas internet ; tout est embarqué dans l'installeur (runtime Java, images, base SQLite) — aucune connexion requise, ni à l'installation ni à l'usage.
- **Installé dans le système** : vrai installeur Windows (raccourci bureau + menu Démarrer + désinstalleur), pas de version portable.
- **Logo du magasin** : celui envoyé par kindmops (flamme + broche shawarma, « SHAWARMA +213 ORIGINAL TASTE », vert/orange) — fichier `logo-magasin.png` dans ce dossier ; à utiliser comme icône de l'application, dans l'en-tête et sur l'écran de connexion PIN.

## Précisions du 2026-12-18 (2) — PIN, calcul, impression
- **PIN optionnel** : activable/désactivable dans les paramètres ; si désactivé, la caisse s'ouvre directement sans code. Comptes admin/vendeurs conservés pour quand il est activé.
- **Calculatrice dans la barre latérale** (icône à gauche, avec Vente / Journal / Stock / Rapports / Réglages).
- **Panneau de calcul à droite** : le ticket en cours (lignes, total, reçu, monnaie).
- **Tuiles cliquables** : chaque clic sur un article = un achat ajouté au ticket (+1).
- **+ / − sur chaque ligne du ticket** : corriger la quantité ou retirer un article si le client change d'avis.
- **Touche Échap** : annuler la commande en cours (avec confirmation).
- **Impression ticket optionnelle** : kindmops a l'imprimante mais pas encore le papier (2026-12-18) — impression désactivée par défaut, activable dans les paramètres ; la vente se valide toujours sans imprimante ni papier, aucun blocage ni message d'erreur, et chaque ticket reste dans le journal pour réimpression plus tard. Boutons « Valider » (Entrée), « Imprimer » et « Réimprimer » quand l'impression est activée. Imprimante du magasin : **Xprinter XP-470B** (photo reçue le 2026-12-18) — thermique directe d'étiquettes 4 pouces, 203 dpi, largeur d'impression max 108 mm, média 20–118 mm (continu, gap, black mark), USB, commandes TSPL/EPL/ZPL/DPL, pilote Windows 7/8/10/11. Le ticket sera imprimé via le pilote Windows ; **Papier confirmé le 2026-12-18 : rouleau continu** (pas d'étiquettes) ; largeur du rouleau inconnue pour l'instant (kindmops n'a pas le rouleau sous les yeux) — réglable dans les paramètres (58/80/100 mm), 80 mm par défaut, avec bouton « Imprimer un ticket test » pour calibrer au premier branchement, hauteur du ticket variable selon les lignes, logo en version noir et blanc simplifiée pour éviter un bloc noir à l'impression. Exemple de ticket : `ticket-exemple.png`. Maquette mise à jour : `maquette-classique-v2.png`.

## Menu en 3 pages de catégories (décidé le 2026-12-18)
Remplace la grille unique des 20 articles : 3 grandes icônes de catégories en haut de l'écran de vente, chaque catégorie ouvre sa propre page, chaque produit est une grande tuile cliquable (1 clic = +1 dans le ticket, qui reste visible à droite sur les 3 pages). Raccourcis Ctrl+1 / Ctrl+2 / Ctrl+3, recherche Ctrl+F sur tout le menu.
1. **Sandwichs, Tacos & Chees** (7) : Sandwich Shawarma 350, Double 450, Box Sandwich 550, Tacos Shawarma 550, Tacos M 500, Chees Crispy Normal 450, Chees Double 650.
2. **Plats & Box** (8) : Box Kentucky 4p 500, 8p 900, Box Crispy 600, Plat Shawarma Arabia 600, Plat Shawarma Moyenne 1000, Plat Mixte 700, Plat Moyenne 1100, Plat Grand 1500.
3. **Suppléments & Boissons** (5) : salade 100, frites 150, sauce Toumia 50, canettes 100, Boissons 1L 150.
Maquette : `maquette-3-categories.png`. Un nouveau produit ajouté par l'admin se range dans une de ces 3 catégories (catégories modifiables par l'admin).

## Ajout de produit et thèmes (2026-12-18)
- **Ajouter un produit oublié** : formulaire admin « Ajouter un produit » (nom, prix DA, catégorie parmi les 3, photo optionnelle, actif/inactif) — le produit apparaît immédiatement dans sa page de catégorie, sans toucher au code ni réinstaller. Maquette : `formulaire-ajout-produit.png`. Même formulaire pour modifier un prix ou désactiver un produit.
- **Thème modifiable dans les réglages** : 1) Vert foncé / Orange feu (identité du magasin, **confirmé comme thème par défaut le 2026-12-18**), 2) Noir & Or en option (maquette `maquette-theme-noir-or.png`). **Prix en bande horizontale** orange sous la photo de chaque tuile (décidé le 2026-12-18, remplace la bande verticale du brief initial). Le changement de thème ne touche ni aux données ni aux pictogrammes.

## Menu officiel de la caisse — 21 articles (confirmé le 2026-12-18, `menu-envoye-2026-12-18.png`)
Ce menu **remplace** les 20 articles du brief initial. Répartition initiale sur 3 pages, **passée à 4 pages le 2026-12-19** (Poutines en page propre, demande kindmops) :
1. **Sandwichs & Tacos** (8) : Sandwich shawarma 350, Chicken Cheese 400, Sandwich shawarma double 450, Chicken Cheese Double 550, Tacos shawarma 550, Tacos M 550, Tacos crispy 600, Tacos mixte 700.
2. **Poutines** (2) : Poutine crispy 450, Poutine shawarma 550.
3. **Box & Plats** (6) : Box Kentucky 4 pièces 500, Plat shawarma Arabia 600, Plat mixte 700, Box Kentucky 8 pièces 900, Plat shawarma moyen (2 pers.) 1000, Grand plat (4 pers.) 1800.
4. **Suppléments & Boissons** (5) : sauce toumia 50, salade 100, frites 150, canettes 100, Boissons 1L 150.
Raccourcis Ctrl+1..4. **Migration base existante** (kindmops a déjà ouvert l'app sur Windows 10) : flag `categories_v2` absent → reclassement unique (suppléments 2→3, Box/Plats 1→2, Poutines restent 1), puis flag posé ; base fraîche seedée directement en 4 catégories. **Tuiles Classique réduites le 2026-12-19** : plafond 300×390 → 220 px de large max (hauteur ≈286), grille 4 colonnes, sans défilement à 1280×800 et 1920×1080 ; Tactile inchangé. Captures : `app/screenshot-vente.png`, `app/screenshot-poutines.png`.
Pictogrammes créés le 2026-12-18 : `21-poutine-crispy`, `22-poutine-shawarma`, `23-tacos-crispy`, `24-tacos-mixte` (planche `pictogrammes-nouveaux-4.png`, versions optimisées 512 px incluses) ; Chicken Cheese / Double réutilisent les photos Chees Crispy / Chees Double. Retirés : Box Sandwich Shawarma, Box Crispy, Plat Moyenne.
21 articles, catégories Sandwichs / Poutines / Tacos / Suppléments / Box & Plats / Boissons. Différences avec les 20 articles du brief initial :
- Nouveaux : Chicken Cheese 400, Chicken Cheese Double 550, Poutine crispy 450, Poutine shawarma 550, Tacos crispy 600, Tacos mixte 700.
- Prix changés : Tacos M 500 → 550 ; Grand plat (4 pers.) 1500 → 1800. (Chees Crispy Normal 450 / Chees Double 650 semblent renommés Chicken Cheese 400 / Double 550.)
- Absents de ce menu : Box Sandwich Shawarma 550, Box Crispy 600, Plat Moyenne 1100.
- Inchangés : Sandwich shawarma 350, Double 450, Tacos shawarma 550, suppléments 50/100/150, Box Kentucky 4p 500 / 8p 900, Plat Arabia 600, Plat mixte 700, Plat shawarma moyen (2 pers.) 1000, canettes 100, Boissons 1L 150.
En attente de confirmation de kindmops : ce menu remplace-t-il les 20 articles de la caisse ?

## Historique des ventes (confirmé le 2026-12-18)
- Oui : chaque vente validée est enregistrée définitivement (date, heure d'Algérie, vendeur, lignes, quantités, prix au moment de la vente, total, reçu, monnaie).
- Écran « Journal / Historique » dans la barre latérale : recherche par date ou période (jour, semaine, mois), par numéro de ticket ou par vendeur ; détail d'un ticket au clic ; réimpression possible.
- Totaux par jour / semaine / mois, meilleures ventes, comparaison de journées (rapports).
- Annulation d'une vente passée réservée à l'admin, tracée dans l'historique (pas de suppression silencieuse).
- Tout reste en local (SQLite) et part dans la sauvegarde automatique ; aucun historique ne dépend d'internet ni de l'impression.

## Décisions techniques proposées (à valider)
1. **Windows 7 confirmé sur le PC du magasin (2026-12-18)** : pile verrouillée **JDK 11 LTS + JavaFX 17 LTS**, runtime embarqué via `jlink`, installeur `.exe` via Inno Setup (open source). Raison : `jpackage` n'existe pas dans JDK 11 (arrivé JDK 14/16) et les JDK récents visent Windows 10+. L'application restera aussi compatible Windows 10 si le PC change. **Décision du 2026-12-18 : construire pour les deux architectures (32 et 64 bits)** — un installeur universel qui détecte l'architecture de Windows et installe le runtime correspondant (même code, mêmes données), pour ne pas dépendre de la réponse. Point à vérifier au moment du packaging : le SDK OpenJFX 17 Windows standard est x64 ; pour le 32 bits, utiliser un JDK « Full » x86 avec JavaFX intégré (type Liberica/Zulu FX) et le tester avant livraison.
2. **Base de données** : SQLite locale (fichier unique, hors ligne, sauvegarde = copie du fichier).
3. **Données** : `%ProgramData%\Shawarma213\Caisse\` — survit à la désinstallation ; l'installeur ne touche jamais ce dossier.
4. **PIN** : jamais en clair, hachés avec sel (PBKDF2).
5. **Deux interfaces, un seul moteur** : Tactile et Classique partagent vente/stock/rapports ; seul l'affichage change.
6. **Open source uniquement** (protocole du 2026-12-17) : OpenJDK, OpenJFX, SQLite, Inno Setup — licences libres, aucun abonnement.

## Ordre de construction proposé
**Feu vert donné par kindmops le 2026-12-18 (« ابدا الخدمة ») — phase 1 construite le même jour.**
1. ✅ Maquettes + pictogrammes (réalistes, optimisés, 21 articles) — Classique, 3 catégories, prix horizontaux, thème vert/orange par défaut, ajout de produit, ticket exemple
2. ✅ **Phase 1 (2026-12-18, dossier `app/`)** : application JavaFX 17 / Java 11 compilée et testée —
   vente 3 catégories (21 produits officiels créés au premier lancement, clic = +1, ticket +/−,
   total/reçu/monnaie, Entrée/Échap, Ctrl+1/2/3, Ctrl+F), journal/historique (filtres dates,
   détail ticket, totaux, annulation admin tracée), produits admin (ajout/modif/désactivation + photo),
   réglages (thème vert-orange/noir-or, PIN on/off haché, Tactile on/off, impression on/off + rouleau
   58/80/100 mm), calculatrice latérale, horloge Algérie, logo magasin, SQLite locale
   (`%ProgramData%\Shawarma213\Caisse`), heap 512 Mo. Tests : compilation javac OK ;
   `--selftest` OK (21 produits, vente 1450/2000/550 enregistrée et relue au journal, ajout produit,
   réglage, PIN) ; lancement interface headless (Monocle) OK avec capture `app/screenshot-vente.png`.
   **Correctif tuiles (2026-12-18, retour kindmops « icônes trop grandes »)** : tuiles responsives
   calculées selon la fenêtre (4 colonnes × 2 lignes) — toute la catégorie (max 8 produits) tient
   sur un seul écran sans défilement, à 1280×800 (tuile ≈186×241 px) comme à 1920×1080
   (tuile plafonnée 300×390 px) ; barre latérale 130 px, ticket 340 px, boutons catégories et
   barre du haut réduits, prix 18 px en bande horizontale, nom 15 px sur 2 lignes max.
   Mode Tactile : grandes tuiles 320×400 px, défilement autorisé. Vérifié par captures headless
   1280×800 catégories 1 et 2 (8/8 tuiles visibles, aucun ascenseur) et 1920×1080 catégorie 1 ;
   recompilation + `--selftest` OK, `dist/caisse.jar` et archive régénérés.
   Scripts Windows : `app/packaging/build-windows.bat`, `installer.iss` (universel 32/64, raccourcis,
   désinstalleur, données conservées), `lancer-caisse.bat`. Archive : `caisse-shawarma-v2-phase1.zip`.
3. ✅ **Phase 2 (2026-12-18)** : **stock** (12 ingrédients courants créés à 0, ajout/modif,
   mouvements entrée/sortie/ajustement avec motif + utilisateur, achats fournisseurs avec
   coût unitaire en moyenne pondérée, alertes stock bas surlignées + badge « Stock (n) »,
   recettes optionnelles par produit avec déduction automatique à la vente, jamais bloquante),
   **rapports** (période jour/semaine/mois/libre, CA, tickets, ticket moyen, meilleures ventes,
   par catégorie, par vendeur, marge brute estimée + % de couverture, comparaisons
   jour/hier et 7j/7j), **sauvegarde** (dossier 2e disque/USB dans Réglages, auto 1×/jour +
   à la fermeture, 7 copies rotation, export manuel, restauration avec confirmation +
   copie de sécurité, `VACUUM INTO`, dossier absent jamais bloquant).
   Tests : compilation JDK 11 OK ; `--selftest` étendu OK (achat pain 100×10 DA / poulet
   10 kg×800 DA, recette sandwich déduite à la vente 98 pains / 9,8 kg, alerte détectée,
   rapport CA 2250 DA / 2 tickets / marge estimée 1040 DA / couverture 62,2 %,
   8 sauvegardes → 7 conservées, restauration aller-retour avec copie de sécurité) ;
   captures headless 1280×800 `app/screenshot-stock.png` et `app/screenshot-rapports.png`
   (données du selftest), tuiles vente 4×2 sans défilement non régressées.
   Archive : `caisse-shawarma-v2-phase2.zip`.
4. **À venir** : impression réelle XP-470B
   (optionnelle, désactivée par défaut, rouleau continu, largeur réglable — quand le papier sera là)
5. **À faire sur PC Windows** : runtimes embarqués (jlink x64 ; JDK 11 x86 « Full » + JavaFX pour le
   32 bits, source à vérifier), compilation Inno Setup, test installation/désinstallation
   Windows 7 32 et 64 bits (données conservées)
6. ✅ **Installeur Windows construit depuis Linux (2026-12-18)** : `Caisse-Shawarma-213-Setup.exe`
   (83 Mo, NSIS 3.09 makensis Linux, script `app/packaging/installer.nsi`, français, icône logo).
   Runtimes cross-buildés par `jlink` Linux sur jmods Windows : **64 bits** = Temurin JDK 11.0.33.1
   Windows x64 + OpenJFX 17.0.13 Windows x64 jmods (runtime 61 Mo, `java.exe` PE32+) ;
   **32 bits** = Liberica JDK 11.0.30 Full Windows i586 (avec LibericaFX, téléchargé de BellSoft/GitHub
   officiel) (runtime 50 Mo, `java.exe` PE32). L'installeur détecte l'architecture (`RunningX64`),
   installe le bon runtime + `caisse.jar` + sqlite-jdbc dans `Program Files\Shawarma213\Caisse`,
   raccourcis Bureau + menu Démarrer, désinstalleur enregistré, données `%ProgramData%` jamais touchées.
   SHA256 : `06c10c1745fe31a6d20d8fea3675636e25cadf9780a22484f7211f6702cabf05`.
   **Limite honnête** : pas encore testé en exécution sur un vrai Windows 7 (32/64) — kindmops testera ;
   SmartScreen peut avertir (exécutable non signé).

## Contrôle clavier complet (2026-12-19, demande kindmops)
Vente sans souris : tuile sélectionnée surlignée (bordure épaisse orange / dorée selon thème, classe CSS `.tile.selected`), flèches ←→↑↓ dans la grille 4 colonnes, **+** ajoute 1 du produit sélectionné, **−** retire 1 (ligne supprimée à 0) — pavé principal et pavé numérique. Clic souris sélectionne aussi. Sélection réinitialisée au changement de catégorie, bornée après recherche. Aucune interception dans les champs de saisie. Touches de fonction affichées dans la barre latérale : **F1** Vente, **F2** Journal, **F3** Produits, **F4** Stock, **F5** Rapport, **F9** Calculatrice (ouvrir/fermer), **F12** Réglages. Ctrl+1..4, Ctrl+F, Entrée, Échap inchangés. Tableau complet dans `app/README.md`. Capture : `app/screenshot-clavier.png`.

## Fonctions caisse essentielles (2026-12-19, approuvées par kindmops)
1. **Clôture de journée (Z)** : bouton Journal/Rapports, récap (tickets, CA net, annulations, remises, fond, espèces attendues), table `clotures`, historique + réimpression du Z si impression activée ; jour clôturé non modifiable (annulation et nouvelle vente du jour refusées avec message clair).
2. **Fond de caisse** : saisie matin (Réglages F12 ou écran de clôture) ; espèces attendues = fond + CA net du jour (remises déjà déduites du total, aucun double comptage).
3. **Ticket en attente** : plusieurs tickets, liste heure/total, rappel ou suppression, persistés en base (`tickets_attente`/`lignes_attente`), survivent au redémarrage.
4. **Remise sur ticket** : % ou DA, affichée écran, total recalculé, enregistrée (`ventes.remise`, `remise_detail`), visible journal/détail, comptée rapports + clôture. Migration sans perte (ALTER/CREATE IF NOT EXISTS).
Selftest étendu : remise 10 % (1100→990), attente rappel/suppression, fond 2000 + CA 3240 = espèces 5240, clôture Z, refus annulation jour clôturé. Capture : `app/screenshot-clavier.png`.

## Version 2.1 finale (2026-12-19)
Regroupe : 4 catégories (Poutines en page propre), tuiles Classique réduites (220 px),
contrôle clavier complet (+/−/flèches/F1-F12), clôture de journée Z, fond de caisse,
ticket en attente, remise %/DA, et lanceur corrigé (retrait de `--module-path` qui
empêchait l'ouverture sur Windows 10 — diagnostic confirmé par kindmops).
Installeur NSIS universel 32/64 bits reconstruit : `Caisse-Shawarma-213-Setup.exe`
(86 214 770 octets), DisplayVersion 2.1, SHA256 :
`f51dab55bf5e33aa38c1648f79d999933fd87694f26e22d6d73c60a082c03a3e`.
Archive de livraison : `Caisse-Shawarma-213-V2.1-21-articles.zip` (Setup + guide),
release GitHub `caisse-v2.1` (remplace l'ancienne release, à publier par le parent).

## Version 2.2 (2026-12-19) — correctif SQLITE_READONLY
Retour kindmops sur Windows : definir le PIN admin echoue avec
`[SQLITE_READONLY] Attempt to write a readonly database`. Cause : la base
`%ProgramData%\Shawarma213\Caisse\caisse.db` creee par le lancement eleve de
la page de fin de l'installeur, illisible en ecriture sans elevation.
Correctif : l'installeur NSIS cree le dossier de donnees et accorde au groupe
Utilisateurs (SID S-1-5-32-545) Modify (OI)(CI) recursif via icacls (repare
aussi les dossiers 2.1 existants a la mise a jour) ; Db.java retire en plus,
en best-effort, l'attribut lecture seule de caisse.db/-wal/-shm au demarrage.
Aucun autre changement (21 articles, 4 categories, clavier, Z, fond, attente,
remise). DisplayVersion 2.2. Setup SHA256 :
`7e41b8450edd780bd244ea5301b0a43daa6c7dc623dc412edc4bcaddfea96568`.
Archive : `Caisse-Shawarma-213-V2.2-21-articles.zip`, release `caisse-v2.2`.

## En cours, NON publie (2026-12-19, demande kindmops) — Tab + fleches
« Ajouter touche de tabulation et deplacement fleches droite/gauche/haut/bas,
mais garder l'application ouverte jusqu'a savoir quoi faire » : construit
localement, **aucune publication** (pas de bump de version, pas d'installeur
reconstruit, release `caisse-v2.2` inchangee), en attente de sa decision.
Changements (Main.java + 2 themes CSS) : tuiles focusables au clavier (focus
reel = tuile selectionnee, clic donne aussi le focus, `.tile:focused` meme
bordure epaisse que `.tile.selected`) ; **Tab / Shift+Tab** tuile suivante /
precedente en boucle sur la vente, y compris depuis recherche / montant recu /
bouton categorie (premier Tab depuis un champ ramene sur la tuile selectionnee) ;
**fleches ←→↑↓** grille 4 colonnes avec boucle (droite apres la derniere ->
premiere, bas -> haut de la meme colonne, haut -> bas de la meme colonne,
categories < 8 et recherche compris) ; **Espace** ajoute 1 du produit
selectionne hors champ de saisie ; focus automatique sur la tuile a l'arrivee
sur la vente et au changement de categorie (clic ou Ctrl+1..4), Ctrl+F garde le
focus recherche ; autres ecrans : Tab natif JavaFX, focus visible (CSS
`:focused` boutons/champs/tableaux, 2 themes). Inchange : +/-, Entree, Echap,
F1/F2/F3/F4/F5/F9/F12, Ctrl+1..4, Ctrl+F.
Pack clavier complet approuve par kindmops le meme jour (« oui, ajoute le pack
complet »), toujours **non publie** : **F6** focus champ Reçu (contenu
selectionne), **F7** dialogue remise (comme le bouton), **F8** mettre le ticket
en attente si non vide sinon ouvrir la liste des tickets en attente (memes
actions que les boutons existants) ; **Ctrl+Z** annule le dernier ajout
(clic / + / Espace / bouton + du ticket), repete pour remonter, pile videe a la
validation, a l'annulation et a la mise en attente / au rappel, sans effet si
vide et sans interception dans un champ de saisie ; **PageDown / PageUp**
categorie suivante / precedente en boucle avec focus tuile ; boutons especes
rapides **500 / 1000 / 2000 DA** dans le panneau ticket (remplissent le recu,
monnaie recalculee) ; **taper une lettre** hors champ demarre la recherche,
**Echap** avec recherche active efface la recherche et revient aux tuiles sans
annuler le ticket (avant, Echap annulait le ticket meme pendant la recherche ;
sans recherche active, Echap garde l'annulation du ticket).
Themes professionnels ajoutes le meme jour a sa demande (« ajoute les quatre
dans Reglages »), toujours **non publies** : Reglages propose **6 themes** —
Vert fonce / Orange feu (**defaut inchange**, valeur `vert-orange`), Noir & Or
(`noir-or`), Emeraude Premium (`emeraude-premium`), Noir & Or Luxe
(`noir-or-luxe`), Clair Pro (`clair-pro`), Braise & Charbon
(`braise-charbon`) — CSS dans `app/src/main/resources/theme-*.css`, choix
applique immediatement et memorise (cle `theme`), valeur inconnue/ancienne ->
defaut, choix existant des utilisateurs conserve. Captures :
`app/screenshot-reglages-themes.png`, `app/screenshot-vente-clair-pro.png`
(theme charge via le reglage stocke).
Icones destinations ajoutees ensuite a sa demande (« supprime les numeros des
touches de fonction et remplace-les par une icone propre a chaque
destination »), toujours **non publiees** : plus aucun numero F ni Ctrl
affiche dans l'interface (barre laterale, categories, panneau ticket,
recherche, VALIDER/Annuler) ; chaque destination a son icone badge colore +
glyphe blanc (`app/src/main/resources/icons/*.png`, 96 px, generees par
`app/generate-icons.py`, lisibles sur les 7 themes et sur bouton actif
orange/dore) : Vente ticket, Journal liste, Produits etiquette, Stock
cartons, Rapport barres, Calculatrice, Reglages engrenage, Recu billet,
Remise %, Attente horloge, categories sandwich/bol/cloche/gobelet.
**Raccourcis clavier inchanges** (F1..F12, Ctrl+1..4, Ctrl+F...), rappeles
en infobulle. Badge alertes stock conserve (« Stock (n) »). Captures :
`app/screenshot-vente-icones.png` (defaut), `app/screenshot-vente-icones-clair.png`
(Clair Pro).
Theme **Verre iOS (liquide)** ajoute ensuite a sa demande (« fond un peu
aqueux comme iOS »), toujours **non publie** : 7e theme dans Reglages
(valeur `verre-ios`, CSS `theme-verre-ios.css`), defaut inchange. JavaFX CSS
n'ayant pas de flou d'arriere-plan (backdrop-filter), l'effet verre liquide
est simule legerement : fond « eau » en degrades radiaux superposes
(emeraude/teal, halo orange), panneaux translucides a bordure claire et
grand rayon, reflet superieur statique, ticket en verre clair, une seule
ombre douce — aucune animation, adapte Win7/i3/4 Go. Captures :
`app/screenshot-vente-verre-ios.png`, `app/screenshot-journal-verre-ios.png`
(theme charge via le reglage stocke).
Puis, a sa demande (« supprime tous les anciens themes, garde seulement
celui-ci »), toujours **non publie** : les 6 anciens themes sont **supprimes
de l'app** (CSS retires de `app/src/main/resources/`, selecteur de theme
retire de Reglages) ; **Verre iOS est le theme unique** et le defaut des
nouvelles installations comme des bases existantes (toute ancienne valeur de
la cle `theme` est normalisee vers `verre-ios` au demarrage). Les aperçus
historiques restent hors app dans `themes-pro/`. Captures :
`app/screenshot-vente-verre-ios.png`, `app/screenshot-reglages-verre-ios.png`
(Reglages sans selecteur de theme).
Puis, a sa demande (« quand je fais une commande, tu donnes un ticket a la
personne et le cuisinier a la commande » ; il a refuse les autres packs de
fonctionnalites proposes), toujours **non publie** : **ticket client + ticket
cuisine**. Chaque vente validee recoit un **numero de commande du jour**
(sequentiel 1, 2, 3..., remis a 1 chaque jour, colonne `numero_commande`
ajoutee par migration, NULL/0 pour les ventes anterieures, visible dans le
Journal). Impression activee : deux travaux separes — ticket client (articles,
prix, remise, TOTAL, recu, monnaie, merci) puis ticket cuisine (en-tete
CUISINE, numero tres grand, heure, quantites, **aucun prix**), meme numero.
Case « Ticket cuisine » dans Reglages (activee par defaut, cle
`ticket_cuisine`), reimpression separee client/cuisine dans le Journal, ticket
test montrant les deux formats, largeur rouleau 58/80/100 mm respectee
(32/42/56 caracteres). Impression toujours optionnelle/non bloquante, apercu
texte tant que le papier XP-470B n'est pas la. Apercu :
`tickets-client-cuisine.png` ; captures `app/screenshot-journal-commande.png`,
`app/screenshot-reglages-cuisine.png`. Selftest etendu : numerotation 1,2,3,
ticket cuisine sans prix, migration ancienne base.
Puis, le meme jour, a sa demande (« non, il n'y en a pas, enleve-la » —
imprimante/tickets non disponibles), toujours **non publie** : le ticket
cuisine + numero de commande sont **retires** et l'app revient a l'etat
precedent (ticket client unique, sans numero de commande, pas de colonne
Commande au Journal, pas de case Ticket cuisine). La colonne
`numero_commande` peut subsister, inutilisee et invisible, dans les bases
creees entre-temps ; les anciennes bases s'ouvrent normalement. Impression
toujours optionnelle/non bloquante.
Puis, a sa demande (« ameliore les icones, rends-les courbees comme iOS,
reduis le catalogue de photos et rends-le professionnel »), toujours
**non publie** : les 14 icones deviennent des **squircles iOS** (coins
continus superellipse, degrade vertical riche par destination, reflet
superieur, ombrage interne, glyphe blanc a ombre douce, bord clair subtil,
PNG 192px regeneres par `app/generate-icons.py`, affiches 34/26/22px) et le
catalogue produits est **reduit et centre** (cartes ~172px a 1280x800 contre
~185px avant, plafond 220->205px, photo clippee aux coins arrondis, pastille
prix 26px, nom 14px sur 2 lignes sans troncature, gaps 14, barre categories
toujours limitee avant le panneau ticket). Captures :
`app/screenshot-vente-pro.png`, `app/screenshot-vente-pro-plats.png`.
Build JDK 11 OK, SELFTEST OK.
Puis selection harmonisee a sa demande (« le select n'est pas harmonieux »),
toujours **non publie** : anneau tuile 2,5px reserve dans tous les etats
(avant 1px -> 5px, contenu decale), rayon exterieur 23 concentrique avec
la photo (rayon 14 + retrait 9 = bordure 2,5 + padding 6,5), degrade
orange de la pastille prix, halo doux ; bordures 2px reservees sur
sidebar/categories/champs (focus sans decalage, rayons conserves),
lignes de tableau/combo/onglets selectionnes dans le meme degrade.
Capture tuile du milieu selectionnee : `app/screenshot-vente-select.png`.
Puis icone Windows refaite a sa demande (« l'icone installee sur Windows
gache la vue, rends-la 3D comme les icones iPhone »), toujours **non
publie** : l'ancien `caisse.ico` etait le logo portrait brut ecrase en
carre (fond texture sombre, textes SHAWARMA/ORIGINAL TASTE illisibles a
32px). Nouvelle icone style iOS 3D generee par `app/generate-app-icon.py`
(squircle superellipse transparent, verre emeraude Verre iOS, broche et
flammes du logo redessinees en degrade avec reflets/ombre, pastille
orange « +213 », aucun petit texte) : master
`app/packaging/caisse-icon-1024.png`, `caisse.ico` multi-tailles
16/24/32/48/64/128/256 (meme nom, NSIS inchangé, references ajoutees
dans l'ancien `installer.iss`), apercu bureau clair/sombre
`app/packaging/apercu-icone-windows.png`, icone de fenetre JavaFX sur
`images/caisse-icon.png` (logo en-tete/PIN inchange). Elle s'appliquera
au prochain build publie ; le raccourci deja installe garde l'ancienne
icone jusque-la. Build JDK 11 OK, SELFTEST OK.

Puis bouton **Info** ajoute a sa demande (i dans un cercle, en bas de la
barre laterale sous Reglages, icone squircle bleue `icons/info.png`
generee par `generate-icons.py`), toujours **non publie** : ouvre la
fenetre « Informations » (verre iOS, icone de l'application) affichant
exactement : Createur de l'application : Ouadah Bensalah Nassim,
+213779111021, Xiion@icloud.com, OUED RHIOU, MUSE AI (pastille orange).
Echap ou « Fermer », focus rendu au bouton Info, aucun changement
d'ecran ni de raccourci. Captures `app/screenshot-vente-info.png` et
`app/screenshot-info.png`. Build JDK 11 OK, SELFTEST OK.

Puis deux correctifs a sa demande (« l'icone dans l'interface n'a pas
change ; quand je veux ajouter un produit, le choix des quatre categories
doit apparaitre »), toujours **non publies** : (1) en-tete (44px) et ecran
PIN (190px) affichent la nouvelle icone iOS 3D `images/caisse-icon.png`
au lieu de l'ancien logo brut `logo-magasin.png` (plus aucune utilisation
dans l'interface ; le fichier reste dans les ressources) ; (2) le
formulaire Produits remplace le menu deroulant de categorie par **4
pastilles visibles** (icone + nom, grille 2x2, fleches clavier, toujours
une categorie choisie, preselection en edition, index = pages de vente).
Selftest etendu : ajout dans Poutines verifie. Captures
`app/screenshot-vente-icone.png` et `app/screenshot-ajout-produit.png`.
Build JDK 11 OK, SELFTEST OK.

Puis modification des prix existants a sa demande (« laisse l'admin
changer les prix existants si on veut les changer » ; precision :
« meme les anciens sont modifiables, et ca se change depuis Produits,
pas depuis l'interface de vente »), toujours **non publie** : aucun
edition de prix sur les tuiles/ticket de vente. Dans **Produits**,
selection d'un produit existant (y compris les 21 produits d'origine),
prix actuel dans le champ **Prix (DA)** avec pas -50/+50, bouton
explicite **Enregistrer le prix** (entree dans le champ aussi),
validation entier > 0 DA (vide/zero/negatif/decimal/texte refuses avec
message clair), confirmation ancien -> nouveau prix. Le nouveau prix
vaut pour les prochaines ventes (tuile relue a l'affichage de la vente) ;
`lignes_vente.prix` et les totaux deja enregistres ne sont jamais
reescrits. Permissions : l'enregistrement etait deja reserve a
`isAdmin`, mais le formulaire restait editable par un vendeur et
**Reglages n'etait pas protege** ; desormais PIN actif + vendeur =
Produits en lecture seule (formulaire desactive) et Reglages reserves a
l'administrateur, PIN desactive = acces admin direct sans demande
supplementaire. Selftest etendu : Sandwich shawarma 350 -> 400 DA,
nouvelle vente a 400, ancienne vente toujours 1450 DA avec ligne a
350, prix zero refuse. Capture produit existant selectionne :
`app/screenshot-modifier-prix.png`. Build JDK 11 OK, SELFTEST OK.

Puis police par defaut facon iPhone a sa demande (« le reste de
l'ecriture comme l'ecriture iPhone, par defaut »), toujours **non
publie** : SF Pro d'Apple n'est pas redistribuable, donc police
**Inter** embarquee (SIL OFL 1.1, licence dans
`app/src/main/resources/fonts/LICENSE-Inter.txt`, telechargee depuis la
release officielle rsms/inter v4.1 puis sous-ensemble latin/accents
francais : Regular/SemiBold/Bold ~60 Ko chacune, ~182 Ko au total,
jar +~95 Ko). `Main.loadFonts()` la charge avant la premiere scene ;
le CSS `.root` la met en premier choix partout (en-tete, sidebar,
categories, tuiles/prix, ticket, recherche, champs, tableaux,
dialogues remise/Info/cloture, calculatrice, PIN, tooltips, popups
combo/date), et les Alert JavaFX recoivent desormais le CSS de la
scene via `styleAlert()` (avant : police JavaFX par defaut). Titres et
boutons en SemiBold facon iOS (famille "Inter SemiBold" nommee dans le
CSS, JavaFX l'enregistrant sous ce nom), gros montants en Bold, corps
en Regular ; replis Segoe UI/Helvetica Neue/Roboto/sans-serif. Seule
exception monospace : le ticket imprime (AWT, alignement colonnes
papier thermique). Aucun texte coupe a 1280x800 (pastilles categorie
du formulaire et boutons -50/+50 reajustes). Captures
`app/screenshot-vente-police-ios.png` et
`app/screenshot-produits-police-ios.png`. Build JDK 11 OK,
SELFTEST OK.

Puis, de retour sur l'application ouverte (2026-12-19, toujours **non
publie**, aucun GitHub, aucun bump de version, installeur non
reconstruit, edition XP non touchee) : **5e categorie Pack & Promotion**
(index 4, icone cadeau squircle iOS `icons/cat-pack.png` generee par
`generate-icons.py`), **vide au depart** (seed toujours 21 produits
[8,2,6,5,0], aucun pack fictif) pour un pack hebdomadaire / une
promotion quand l'activite est calme. Barre des 5 categories toujours
limitee a la zone produits (jamais sur le ticket blanc), libelles
complets sur une ligne a 1280x800 et 1920x1080 (police cat-btn 12,5px,
icones 20px) ; Ctrl+1..5, PageUp/PageDown en boucle sur 5. Page Pack
vide : etat vide explicite « Aucun pack pour le moment — ajoutez-en
depuis Produits », focus clavier sur le bouton de categorie, fleches/
Tab/Espace sans danger avec 0 tuile. Un pack est un produit ordinaire
ajoute depuis **Produits** (5 pastilles de categorie, photo
optionnelle, icone cadeau par defaut sans photo) avec un champ
**Composition / description** libre multi-ligne et quantites libres
(ex. « 2x Sandwich shawarma + 1 Plat Arabia + 2 Boissons + Sauce
toumia », plusieurs plats possibles, aucune liste de composants
imposee) et **UN prix unique fixe par l'admin** : la regle « chaque
article son prix » ne s'applique pas dans le pack, aucun calcul
automatique depuis les composants, aucune planification/expiration.
Vente = **une seule ligne** au prix du pack (+/-, remise, attente,
journal, rapports par categorie Pack & Promotion, cloture Z
inchanges) ; composition affichee en petit sur la tuile (3 lignes,
ellipsis propre, tooltip complet), sur le ticket en cours, dans le
detail journal et sur le ticket imprime (lignes decoupees 58/80mm).
Colonne `composition` ajoutee par migration a `produits`,
`lignes_vente` et `lignes_attente` (defaut '', anciennes bases
verifiees) : les lignes gardees copient nom/prix/composition au
moment de la vente, un changement de prix/composition ulterieur ne
reescrit pas l'historique. Recette stock optionnelle comme les autres
produits. Meme demande : boutons especes rapides **cumulatifs**
(+ 500 / + 1000 / + 2000, chaque appui ajoute au recu ; ex. total
3600, client 4000 = 2000+2000, monnaie 400 ; saisie manuelle
inchangee, l'appui suivant ajoute a la valeur tapee). Selftest etendu
OK : categories [8,2,6,5,0], especes 2000+2000=4000/monnaie 400 et
2000+1000+500=3500, pack « Pack semaine » 1200 DA categorie 4 vendu
en 1 ligne, rapport Pack qte 1 CA 1200, composition persistee
(produit/ligne/attente/ticket), prix 1200->1300 historique preserve,
migration ancienne base sans composition. Captures 1280x800
`screenshot-vente-5-categories.png`, `screenshot-pack-vide.png`,
`screenshot-pack-tuile.png` (pack de test du selftest, 1300 DA apres
changement de prix), `screenshot-produits-pack.png` (5 pastilles +
composition, formulaire entier visible), et 1920x1080
`screenshot-pack-vide-1920.png`. Build JDK 11 OK, SELFTEST OK.


Achats quotidiens + bilan (2026-12-19, demande kindmops « اضف خانة
المشتريات ... صوالح لي شريتهم ولا لي نشريهم يوميا », puis « كي شغل تولي
كاين خانة المشتريات وخانة المبيعات باش نعرف لا ربحت ولا خسرت ») :
onglets Stock = **Stock | Achats du jour | Historique** | Mouvements |
Recettes. **Vide au depart** (« خليها خاوية حتى من بعد نعمروها ») :
aucun achat pre-rempli, article texte libre, etat vide explicite.
Table `achats` existante etendue par migration (article, categorie
Ingredients/Boissons/Emballage/Autre, unite, prix_unitaire, note,
utilisateur ; ingredient_id nullable) : anciens achats fournisseurs
conserves (article/unite repris de l'ingredient, prix = total/qte).
Saisie : date (aujourd'hui par defaut), article, categorie, quantite +
unite (kg/L/piece/carton/paquet/g, editable), prix unitaire, total
automatique, fournisseur/note optionnels ; mode explicite **Depense
seulement** (aucun stock fictif) ou **Au stock** (ingredient choisi :
quantite + cout moyen pondere). Edition/suppression admin, vendeur
PIN actif lecture seule ; inversion stock exacte a la suppression/
edition, refusee avec explication si deja consomme (jamais negatif
silencieux). Historique periode + recherche, totaux jour/7j/mois.
**Bilan Ventes - Achats** (CA net apres remise - depenses) dans
Achats du jour, Historique et Rapports, signe vert/rouge, etiquete
honnêtement « pas un benefice net » ; Rapports : Achats (depenses) en
ligne separee, jamais deduits une deuxieme fois de la marge estimee.
Cloture Z : total achats du jour affiche (informatif, non deduit des
especes attendues) ; journee cloturee = achats verrouilles comme les
ventes. Sauvegarde : achats dans la base, archive/restauration
verifiees. Selftest : depense libre 2x500=1000 sans stock, achat
stock poulet 2kgx900 cout moyen recalcule, edition/suppression,
inversion exacte, suppression consommee refusee, historique/recherche,
bilan isole ventes 10000 - achats 3500 = +6500 et jour negatif -1000,
migration ancienne table achats, archive achats 11640/4 restaures,
Z achats 11640, achat apres cloture refuse. Captures 1280x800
`screenshot-achats-vide.png` (etat vide), `screenshot-achats.png`
(ventes 10000 - achats 3500 = +6500), `screenshot-historique.png`.
Charges trimestrielles : **reportees
a la demande de kindmops** (« نحي قاع لي قتلك عليهم من بعد نخمم فيهم
ونزيدهم »), non implementees.


## Version 2.3 (2026-12-19) — fermeture du projet, publication
Ordre kindmops : « اغلق المشروع وطلعو في github وبعثلي الرابط باش نحملو ».
Regroupe tout le travail ouvert depuis 2.2 : clavier complet, icones
squircle iOS, theme unique Verre iOS, catalogue reduit, selection
harmonieuse, icone Windows 3D, bouton Info (credit createur), icone
en-tete/PIN, pastilles categories ajout produit, prix admin depuis
Produits seulement, police Inter type iPhone, **Pack & Promotion**
(5e categorie vide), especes rapides cumulatives +500/+1000/+2000,
sauvegarde toujours active, **Achats quotidiens + bilan Ventes-Achats**
(vide au depart). Charges trimestrielles reportees a sa demande, non
implementees. Installeur universel 32+64 bits NSIS, metadonnees 2.3,
correctif icacls ProgramData conserve, donnees preservees a la mise a
jour et a la desinstallation. Archive
`Caisse-Shawarma-213-V2.3-21-articles.zip` (Setup + guide Darija),
release `caisse-v2.3` « Caisse Shawarma +213 V2.3 — 21 articles +
Pack & Promotion », remplace 2.2 (regle : seulement la plus recente).
Setup SHA256 : `1dc0c9622ca244597ad3dc2054cf06a3a461d1ad1e47b7b0c01381020b557c91`.
