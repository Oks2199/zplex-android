# Movynex — consignes du projet

Ce fichier contient les règles persistantes à respecter lors de toute modification du dépôt.

## Reprise du projet

- Lire ce fichier (`AGENTS.md`) en entier, puis `PROJECT_CONTEXT.md`, `progress.md` et `README.md` en entier avant de commencer une nouvelle session de travail.
- Traiter `PROJECT_CONTEXT.md` comme la source de vérité pour les chemins, la compilation, la signature, Google Cloud, Google Sites et l'historique technique.
- Maintenir le dossier de reprise après toute modification de la procédure de build, de la signature, d'OAuth, des services externes ou des emplacements de livraison.
- Ne jamais ajouter de valeur secrète au dossier de reprise, même pour faciliter une session future.

## Identité du produit

- Le nom public de l'application est **Movynex**.
- L'identifiant Android officiel est `com.cursedcrew.movynex`. Ne jamais le changer pour une mise à jour existante.
- Le namespace Kotlin historique `zechs.zplex` reste interne tant qu'une migration complète, planifiée et testée n'est pas explicitement demandée.
- Les noms internes historiques peuvent rester dans les packages, identifiants de vues et fichiers de navigation. Ils ne doivent jamais être affichés à l'utilisateur.
- Aucune mention visible de l'ancien nom ZPlex ne doit apparaître dans l'application, son icône, ses notifications, ses dossiers de téléchargement ou le parcours OAuth.
- Conserver la licence MIT et les crédits nécessaires du projet open source d'origine.

## Identité graphique

- L'icône Android utilise le monogramme **M** bleu/violet centré sur fond `#15171D`, avec une marge suffisante dans les masques des lanceurs.
- Les couches release sont `app/src/main/res/mipmap-*/ic_launcher_foreground.png`.
- Les variantes debug et monochromes doivent rester cohérentes avec la release et ne contenir aucun ancien visuel.
- Le mot-symbole horizontal est `app/src/main/res/drawable-nodpi/movynex_wordmark.png`.
- L'icône d'application Fire TV reste le monogramme **M**. La bannière TV déclarée dans `android:banner` utilise le mot-symbole centré sur un fond sombre au format 16:9. Le lanceur Amazon du Stick testé reprend l'icône carrée pour les APK installées hors Appstore.
- Sur l'accueil, afficher le mot-symbole dans la barre supérieure. Sur les autres écrans, conserver les titres fonctionnels.
- Toute ressource de marque doit rester lisible sur fond sombre et dans les masques Android ronds, carrés ou adaptatifs.
- Afficher les affiches et portraits TMDB dans un cadre vertical `2:3` avec `centerCrop` : les rares sources dans un autre ratio doivent être recadrées, jamais étirées ni autorisées à modifier la hauteur d'une carte.

## Version et compatibilité

- Version livrée de référence : `versionName = 1.0.12`, code 19 sur téléphone et code 21 sur Fire TV.
- La release téléphone utilise l'API minimale 31 et `arm64-v8a`. La compilation et la cible sont à l'API 36.
- Pour Fire OS 8, la release est activée avec `-PmovynexFireTv=true`. Elle utilise l'API minimale 30 et `armeabi-v7a`, et conserve l'identifiant `com.cursedcrew.movynex.firetv.debug` de l'installation Fire TV existante.
- Incrémenter `versionCode` pour chaque APK destinée à remplacer une version déjà installée.
- Utiliser un `versionName` au format `MAJEUR.MINEUR.CORRECTIF`.
- Préserver les réglages locaux, la connexion Google Drive, l'indexation, l'historique et les téléchargements lors des mises à jour.
- Ne pas renommer une base de données, une clé DataStore ou un stockage persistant sans migration compatible.

## Google Drive et OAuth

- Projet Google Cloud : **Movynex Personal**.
- Nom public OAuth : **Movynex**.
- Client OAuth : **Movynex Android**, de type application de bureau.
- Scopes attendus : `https://www.googleapis.com/auth/drive.readonly` pour lire les vidéos et `https://www.googleapis.com/auth/drive.appdata` pour la synchronisation privée.
- URI de redirection attendue : `http://127.0.0.1:53682/`.
- Audience : externe ; statut : **In production**.
- Domaine autorisé pour les pages Google Sites : `google.com`.
- Pages publiques :
  - `https://sites.google.com/view/movynex/home`
  - `https://sites.google.com/view/movynex/privacy-policy`
  - `https://sites.google.com/view/movynex/terms-of-service`
- Ne jamais recréer ou remplacer le Client ID, le Client Secret, les scopes ou l'audience sans demande explicite.
- Un changement de scope impose normalement une nouvelle autorisation Google aux utilisateurs.
- Ne jamais écrire les identifiants OAuth, codes d'autorisation, jetons ou clés d'API dans Git ou dans une réponse utilisateur.
- Le trafic HTTP en clair autorisé dans le manifeste sert au retour OAuth local sur `127.0.0.1` et aux commandes DLNA sur le réseau local. Préserver ces deux usages lors d’une modification de la configuration réseau.

## Lecture Google Drive

- Conserver le lecteur OAuth direct actuellement fonctionnel.
- La tentative basée sur le sélecteur Android SAF est conservée sur `codex/saf-migration`, mais elle n'est pas destinée à la release : le fournisseur Google Drive peut charger un MKV en entier avant de permettre les recherches nécessaires à MPV, ce qui provoque un long écran noir.
- Ne pas réintroduire la migration SAF sans test concluant de lecture immédiate et de déplacement dans une vidéo distante.
- Toute conversion de nombres doit être indépendante de la langue du téléphone, notamment avec la locale française.
- Sur une fiche de série, conserver l'accès à toutes les saisons et à tous les épisodes, même lorsqu'aucun fichier n'est présent sur le Drive.
- Seuls les épisodes associés à un fichier Drive ou hors ligne doivent lancer MPV ; un épisode absent doit rester consultable comme fiche informative.
- Les disponibilités françaises des séries et saisons proviennent de TMDB/JustWatch, doivent conserver l'attribution JustWatch et ne doivent jamais être présentées comme une disponibilité garantie épisode par épisode.

## Bibliothèque et Ma liste

- Dans les tables historiques `movies` et `shows`, un média avec `fileId` appartient à la Bibliothèque Drive ; un média enregistré sans `fileId` appartient à Ma liste.
- Une indexation qui détecte sur Drive un média de Ma liste doit lui attribuer son `fileId`, ce qui le déplace automatiquement vers la Bibliothèque sans créer de doublon.
- La synchronisation Drive ne doit jamais supprimer les lignes de Ma liste et un média retiré du Drive ne doit pas être automatiquement réinscrit dans Ma liste.
- Sur une fiche, le bouton Ma liste ne doit jamais permettre de supprimer un média de la Bibliothèque. Il doit distinguer « Ajouter à ma liste », « Dans ma liste » et « Dans la bibliothèque ».
- La navigation principale conserve trois destinations : Accueil, Bibliothèque et Ma liste. Sur TV, elles se trouvent dans la barre supérieure horizontale, avec la loupe et les réglages. Sur téléphone, les trois destinations restent dans la barre inférieure et la loupe dans les barres supérieures.
- La déconnexion Google Drive doit conserver la dernière Bibliothèque connue et Ma liste ; elle ne doit pas convertir la Bibliothèque en éléments de Ma liste.
- Le profil partagé utilise le même compte Google sur téléphone et TV. Le téléphone initialise le profil avec Ma liste et la progression locales, même lorsqu'elles sont vides. La TV attend ce profil et adopte son état à la première synchronisation. Les changements suivants circulent dans les deux sens.
- La synchronisation du profil conserve les entrées indexées de la Bibliothèque et les téléchargements locaux. Elle enregistre aussi les retraits et associe chaque progression à son film ou à sa saison et son épisode.
- Afficher le badge « Vu » sur les films terminés dans la Bibliothèque, Ma liste et leurs rangées d'accueil. Dans une saison, afficher le badge sur chaque épisode terminé. Utiliser la même règle de fin de lecture que pour la reprise.

## Accueil

- Conserver l'ordre logique suivant : bannière, Continuer la lecture, Sur votre Drive, Ma liste, séparateur À découvrir, Tendances de la semaine, Actuellement au cinéma, Disponibles en streaming en France, Sur mes plateformes, puis les rangées Action, Aventure, Comédie, Science-fiction, Thriller, Policier, Horreur et Animation. Toute rangée vide disparaît. L'action de choix des plateformes reste disponible.
- La bannière privilégie un média présent sur le Drive. Un média externe doit porter un libellé « Au cinéma » ou indiquer sa plateforme française ; toute donnée de plateforme conserve l'attribution JustWatch.
- La bannière utilise une grande affiche TMDB verticale `2:3` sur téléphone et un visuel de fond TMDB en paysage sur TV. Le titre, le type, l'année, la note et l'origine sont superposés sur un dégradé. Le bouton « Voir la fiche » ouvre les détails du média.
- Continuer la lecture affiche uniquement une lecture réellement commencée, non terminée et encore associée à une source Drive ou hors ligne. Un épisode doit conserver la référence du fichier exact utilisé pour la lecture.
- Dans « Continuer la lecture », une carte de série ouvre directement le lecteur à la position enregistrée pour l'épisode affiché. La fiche de la série mène à la liste complète des saisons et des épisodes sur téléphone et sur TV.
- Sur votre Drive est trié par date d'ajout et exclut les médias déjà affichés dans Continuer la lecture. Ma liste contient uniquement les médias enregistrés qui ne sont présents ni sur le Drive ni hors ligne.
- Les tendances TMDB sont mondiales et utilisent la fenêtre hebdomadaire avec des métadonnées françaises ; ne jamais les présenter comme des tendances spécifiquement françaises.
- Les sorties cinéma utilisent la région `FR`. Les suggestions de streaming utilisent `watch_region=FR` et les modes `flatrate`, `free` ou `ads`, jamais l'endpoint des séries actuellement diffusées.
- Afficher les rangs du Top 10 hebdomadaire et les dates cinéma françaises connues sur les affiches. Conserver la rangée de streaming générale et l'attribution JustWatch pour les deux rangées de streaming. La sélection des plateformes est propre à chaque appareil.
- Les raccourcis des genres sous À découvrir sur TV donnent le focus à la première affiche de leur rangée. « Voir tout » ouvre la grille du genre avec les choix Tout, Films et Séries. « Tous les genres » donne aussi accès à Drame, Fantastique, Romance, Documentaire, Historique, Guerre, Western et Famille.

## Clés API, jetons et signature

- TMDB et OMDb sont injectés depuis `local.properties` en local et depuis les secrets GitHub en CI.
- La release téléphone doit rester signée avec la clé **Cursed Crew**. La release Fire TV doit conserver le certificat de la version Fire TV déjà installée.
- Variables de signature attendues : `MOVYNEX_KEYSTORE_PATH`, `MOVYNEX_KEYSTORE_PASSWORD`, `MOVYNEX_KEY_ALIAS` et `MOVYNEX_KEY_PASSWORD`.
- Ne jamais afficher, copier dans les journaux, committer ou remplacer une clé, un mot de passe ou un secret.
- Dette de sécurité connue : certains appels `Log.d` historiques exposent le client OAuth ou les jetons dans les journaux de diagnostic. Les supprimer avant toute distribution plus large que le cercle familial.

## Construction et livraison

- Utiliser JDK 17. Le workflow `.github/workflows/android.yml` teste le debug puis produit une release ARM64 signée.
- Un push sur `main` déclenche automatiquement une construction GitHub.
- Un lancement manuel GitHub Actions ne voit que les commits déjà présents sur la branche distante sélectionnée ; il ne peut jamais tester des modifications locales non poussées.
- Dans l'environnement Codex Windows, l'erreur Gradle `Unable to establish loopback connection` peut survenir avant la configuration du projet. Après confirmation par une tentative avec `--stacktrace`, la traiter comme une limite de l'environnement, ne pas modifier Gradle pour la contourner et utiliser GitHub Actions pour la validation complète.
- Si Gradle est bloqué localement, une pull request vers `main` permet de valider les tests et l'APK debug sans produire de release signée. La livraison se fait ensuite seulement après validation et accord explicite pour intégrer ou pousser sur `main`.
- Ne pas pousser une modification applicative sur `main` sans accord explicite de l'utilisateur pour lancer la construction.
- Pour une modification exclusivement documentaire, un commit contenant `[skip ci]` peut être utilisé afin d'éviter une construction inutile.
- Avant une livraison, exécuter les tests unitaires et vérifier la release signée. Livrer des APK de mise à jour en mode release pour le téléphone et le Fire TV.
- Vérifier au minimum le package, `versionCode`, `versionName`, le libellé Movynex, l'architecture de l'appareil, les clés API, l'alignement ZIP et la signature de l'installation à remplacer.
- Copier uniquement l'APK finale vérifiée dans `H:\Downloads` lorsque l'utilisateur demande une livraison.
- Après la copie, vérifier que l'APK source et l'APK livrée possèdent exactement la même empreinte SHA-256.
- Garder `dist/` hors de Git.

## Documentation et suivi

- `README.md` décrit l'installation, l'utilisation, le nommage des médias, OAuth et le développement.
- `PROJECT_CONTEXT.md` contient toutes les informations nécessaires à la reprise du projet dans une nouvelle conversation.
- `progress.md` décrit uniquement l'état réel, les livraisons vérifiées, les validations restantes et la dette connue.
- Mettre `README.md`, `PROJECT_CONTEXT.md` et `progress.md` à jour après une étape importante, sans y inscrire de secret. Modifier `AGENTS.md` lorsque les règles persistantes ou la version livrée de référence changent.
- Ne pas annoncer une modification comme publiée, testée ou installée sans preuve correspondante.

## Qualité des modifications

- Avant d'ajouter ou de modifier un élément d'interface, examiner les écrans qui ont le même rôle et réutiliser leurs composants, styles et états. Comparer les mêmes états côte à côte avant de valider le rendu.
- Dans les menus TV, le contour indique la cible de la télécommande et le fond plein indique la rubrique, l'onglet ou le filtre actif. Les deux repères se combinent quand la cible est aussi active.
- Préserver les changements existants de l'utilisateur et éviter les refactorisations sans rapport avec la demande.
- Vérifier les écrans concernés avant de déclencher une release après une modification visuelle.
- Conserver `origin` sur le fork familial et `upstream` sur le dépôt ZPlex d'origine.
- Ne pas fusionner `codex/saf-migration` dans `main` sans demande et validation explicites.
