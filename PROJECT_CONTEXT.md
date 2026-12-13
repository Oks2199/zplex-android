# Movynex — dossier de reprise

Ce document rassemble les informations nécessaires pour reprendre le projet dans une nouvelle conversation sans recommencer les recherches. Il ne doit contenir aucun mot de passe, jeton, code OAuth ni valeur de clé API.

## Ordre de lecture pour une nouvelle conversation

1. Lire `AGENTS.md` avant toute modification.
2. Lire ce fichier en entier.
3. Lire `progress.md` pour connaître le dernier état livré et les validations restantes.
4. Lire `README.md` en entier pour l'utilisation de l'application et les conventions de nommage des médias.
5. Lire `LANGUAGE_AUDIT.md` avant toute modification liée aux langues, aux ressources, à TMDB ou au cache de métadonnées.
6. Vérifier `git status`, la branche courante et les derniers commits avant d'écrire quoi que ce soit.

Message de départ conseillé dans une nouvelle conversation :

```text
Reprends le projet Movynex dans F:\Developpement\zplex-android. Lis entièrement AGENTS.md, PROJECT_CONTEXT.md, progress.md et README.md avant toute action. Vérifie ensuite l'état Git et résume-moi l'état actuel sans modifier ni reconstruire l'application tant que je ne l'ai pas demandé.
```

## Objectif et périmètre

Movynex est une application familiale issue de ZPlex. Son dépôt source est public et les APK préconfigurées restent réservées à la famille. L'application parcourt une vidéothèque Google Drive, enrichit les titres avec TMDB et OMDb, puis lit les vidéos avec MPV. Elle est prévue pour deux ou trois utilisateurs connus et n'est pas destinée au Google Play Store.

Le dépôt d'origine reste crédité et la licence MIT doit être conservée. Les noms techniques historiques peuvent rester internes, mais aucun ancien nom ZPlex ne doit être visible dans l'expérience Movynex.

## Dépôt Git

- Dossier de travail Windows : `F:\Developpement\zplex-android`
- Dépôt familial `origin` : `https://github.com/Oks2199/zplex-android.git`
- Dépôt d'origine `upstream` : `https://github.com/ZPlexLabs/zplex-android.git`
- Branche de livraison : `main`
- Release applicative 1.0.1 : commit `5b51e09`
- Release applicative 1.0.2 : commit `302d08d`
- Release applicative 1.0.3 : commit `2fae67b`
- Release applicative 1.0.4 : commit `16f1c55`
- Release applicative 1.0.5 : commit `df231c0`
- Release applicative 1.0.6 : commit de fusion `fdf4e01`
- Première refonte générale de la documentation : commit `031be35`
- Workflow : `.github/workflows/android.yml`
- Release applicative 1.0.12 : commit `753b1d8` et [build GitHub Actions réussi](https://github.com/Oks2199/zplex-android/actions/runs/46708288301).
- Release applicative 1.0.11 : commit `74356f0` et [build GitHub Actions réussi](https://github.com/Oks2199/zplex-android/actions/runs/46695537837).
- Page GitHub Actions : `https://github.com/Oks2199/zplex-android/actions`
- Visibilité GitHub vérifiée : dépôt public et fork du projet d'origine

Un push applicatif sur `main` déclenche les tests et la construction. Il faut l'accord explicite de l'utilisateur avant ce push. Un commit uniquement documentaire peut utiliser `[skip ci]` afin de ne pas produire inutilement une nouvelle APK. Le dépôt étant public, aucun secret, identifiant privé ou fichier de signature ne doit y être ajouté, même temporairement.

## Identité Android à préserver

- Nom public : **Movynex**
- Package téléphone installé : `com.cursedcrew.movynex`
- Namespace Kotlin historique : `zechs.zplex`
- Projet Gradle : `Movynex`
- Version livrée pour téléphone : `versionCode = 19`, `versionName = 1.0.12`
- Android minimum : API 31
- Android cible et compilation : API 36
- Architecture distribuée : `arm64-v8a`
- Variante debug : package `com.cursedcrew.movynex.debug`, suffixe de version `-DEBUG`

Pour toute mise à jour destinée à remplacer l'application installée, conserver impérativement le package et la signature, puis augmenter `versionCode`. Changer le package créerait une seconde application ; changer la clé empêcherait Android d'accepter la mise à jour.

## Clé de signature Cursed Crew

La release Movynex est signée avec la clé **Cursed Crew**, également utilisable pour signer d'autres projets Android. Une même clé peut signer plusieurs packages différents. En revanche, toutes les futures mises à jour de `com.cursedcrew.movynex` doivent continuer à utiliser cette clé précise.

- Format reconstruit dans GitHub Actions : PKCS#12, fichier temporaire `cursedcrew-release.p12`
- Organisation inscrite dans le certificat : **Cursed Crew Studio**
- Empreinte SHA-256 du certificat : `88bc4c54789d5bc00a921425ea7a92e2d66aa72c29d37d25c63e9cb242b76832`
- La clé privée et ses mots de passe ne sont pas dans Git.
- Aucun fichier `.p12`, `.jks` ou `.keystore` n'est actuellement conservé dans ce dépôt.
- Le workflow reconstitue temporairement la clé depuis les secrets GitHub, construit l'APK, puis l'environnement GitHub est détruit.

Secrets GitHub nécessaires à la signature :

```text
CURSED_CREW_KEYSTORE_BASE64
CURSED_CREW_KEYSTORE_PASSWORD
CURSED_CREW_KEY_ALIAS
CURSED_CREW_KEY_PASSWORD
```

Variables lues par Gradle pour une signature locale :

```text
MOVYNEX_KEYSTORE_PATH
MOVYNEX_KEYSTORE_PASSWORD
MOVYNEX_KEY_ALIAS
MOVYNEX_KEY_PASSWORD
```

Point de sauvegarde important : GitHub ne permet pas de relire la valeur d'un secret après son enregistrement. La construction distante fonctionne actuellement, mais aucune copie privée originale du fichier Cursed Crew n'a été retrouvée dans le dépôt, les autres projets de développement parcourus, les téléchargements ou les emplacements utilisateur courants. Il faut conserver une copie chiffrée hors du dépôt, avec l'alias et les mots de passe dans un gestionnaire de mots de passe. Ne jamais régénérer une nouvelle clé pour une mise à jour de Movynex.

La valeur de l'alias n'est volontairement pas documentée : elle est stockée dans `CURSED_CREW_KEY_ALIAS`. Une nouvelle conversation ne doit ni la deviner ni remplacer le secret si elle n'a pas reçu la valeur de façon privée.

## Clés TMDB et OMDb

Deux clés sont nécessaires pendant la compilation :

```text
TMDB_API_KEY
OMDB_API_KEY
```

En local, elles sont présentes dans `local.properties`, qui est ignoré par Git. Dans GitHub Actions, elles sont enregistrées dans les secrets du dépôt sous les mêmes noms. Ne jamais recopier leurs valeurs dans la documentation, un commit ou une discussion.

## Compilation locale en ligne de commande

Android Studio n'a pas besoin d'être ouvert. Les composants installés sur cette machine sont :

- SDK Android : `C:\Users\Utilisateur\AppData\Local\Android\Sdk`
- plateformes présentes jusqu'à `android-36`
- runtime Java d'Android Studio : `C:\Program Files\Android\Android Studio\jbr`
- Gradle Wrapper : version 8.13
- Android Gradle Plugin : version 8.12.2
- bytecode Java/Kotlin ciblé : Java 17

Le `java` global de Windows pointe encore vers Java 8. Il ne faut donc pas lancer Gradle sans sélectionner d'abord le runtime récent. Dans une nouvelle fenêtre PowerShell :

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
Set-Location 'F:\Developpement\zplex-android'
```

Vérifier que `local.properties` contient, sans le committer :

```properties
sdk.dir=C\:/Users/Utilisateur/AppData/Local/Android/Sdk
TMDB_API_KEY=<valeur privée>
OMDB_API_KEY=<valeur privée>
```

Tests et APK debug :

```powershell
.\gradlew.bat clean testDebugUnitTest assembleDebug
```

APK ARM64 debug attendue :

```text
app\build\outputs\apk\debug\app-arm64-v8a-debug.apk
```

Une release locale exige en plus une copie privée de la clé Cursed Crew et les quatre variables `MOVYNEX_*` :

```powershell
.\gradlew.bat clean testDebugUnitTest assembleRelease
```

APK ARM64 release attendue :

```text
app\build\outputs\apk\release\app-arm64-v8a-release.apk
```

### Émulateur Android TV de test

Le 13 décembre 2026, le SDK de test `dist/tv-preview/sdk` et l’appareil virtuel `dist/tv-preview/avd` ont été supprimés avec son état local et ses instantanés. Les captures et les données de démonstration sont toujours dans `dist/tv-preview/`. Le SDK de compilation reste celui indiqué par `sdk.dir` dans `local.properties`. Gradle recrée `app/build` et `mpv/build` lors d’une compilation.

1. Dans Android Studio, installer Android Emulator via le gestionnaire de SDK. Dans **Device Manager**, créer un appareil virtuel avec un profil TV et l’image **Android TV API 36 x86_64**. Pour retrouver les réglages de l’ancien appareil `MovynexTv`, choisir une définition de 1920 × 1080 et 3 Gio de RAM. [Documentation Android Studio](https://developer.android.com/studio/run/managing-avds)
2. Démarrer l’émulateur, puis compiler et installer l’APK debug x86_64. Avec un seul émulateur actif, `adb -e` le sélectionne même si un appareil physique est connecté.

   ```powershell
   .\gradlew.bat :app:assembleDebug
   $adbTvPreview = 'C:\Users\Utilisateur\AppData\Local\Android\Sdk\platform-tools\adb.exe'
   & $adbTvPreview -e install -r 'app\build\outputs\apk\debug\app-x86_64-debug.apk'
   ```

### Mise à jour Fire TV sous Fire OS 8

Le Fire TV Stick 4K Max de deuxième génération fonctionne sous Fire OS 8 (Android 11, API 30) et exécute les applications en ARM 32 bits. Compiler la variante release avec le même JDK et les paramètres OAuth locaux.

```powershell
.\gradlew.bat -PmovynexFireTv=true :app:testFireTvReleaseUnitTest :app:assembleFireTvRelease :app:lintFireTvRelease
```

La variante non débogable `fireTvRelease` produit une APK `armeabi-v7a` dans `app\build\outputs\apk\fireTv\release\`. Elle garde le package installé `com.cursedcrew.movynex.firetv.debug` et le certificat du keystore local utilisé pour les précédentes APK Fire TV. L'empreinte SHA-256 de ce certificat est `08c9155d9faffd5438f652b8f60ae066c30dadf1c71623d6203d31e579b91b72`. Le suffixe de l'identifiant est interne. La version affichée est `1.0.12` et le code 21 succède au code 20. L'APK conserve l'entrée pour le lanceur TV.

Les APK livrées de la 1.0.12 sont `H:\Downloads\Movynex-1.0.12-code19.apk` pour le téléphone et `H:\Downloads\Movynex-1.0.12-FireTV-ARMv7-code21.apk` pour le Stick. Leurs copies vérifiées sont dans `dist/movynex-1.0.12-code19-21/`. Le Fire Stick a installé le code 21 par-dessus le code 20 en conservant la date de première installation. Les empreintes et les validations figurent dans `progress.md`.

L'interface TV est sélectionnée par le mode télévision d'Android. Les ressources `layout-television` et `values-television` sont communes à la variante Fire TV et au debug standard lancé sur un émulateur Android TV. Une barre horizontale en haut regroupe Accueil, Bibliothèque, Ma liste, la recherche et les réglages. Le contour marque la cible de la télécommande et la pastille indique la destination ouverte. L'accueil TV utilise le visuel TMDB en paysage avec un dégradé et le bouton « Voir la fiche ». Le parcours de connexion 1.0.7 est décrit dans la section Google Cloud et OAuth.

La navigation principale, les onglets Films/Séries et les filtres TV par type reprennent les mêmes ressources de couleur. `showTelevisionFocus` dessine le contour en respectant la forme et le contraste du contrôle. Les onglets et les options de dialogue reprennent ces mêmes dimensions et couleurs dans leurs ressources Android. Sur l'accueil, la flèche bas vise la rangée interactive suivante et conserve la colonne lorsque cette rangée le permet.

Les fenêtres de filtres, les confirmations, les options du lecteur, la liste de lecture et l'écran de récupération disposent également d'une présentation TV. Les destinations internes Découvrir et À venir sont testables depuis le graphe de navigation avec le build debug. La validation de l'interface est suivie dans `progress.md`.

#### Installation sur le Fire TV Stick depuis un PC

Relier le PC et le Stick au même réseau, activer le débogage ADB dans les options développeur du Stick et relever son adresse IP. Depuis PowerShell, remplacer `ADRESSE_IP_DU_STICK` par cette adresse. À la première connexion, accepter la demande de débogage affichée sur le téléviseur avant de lancer l'installation.

```powershell
$adbFireTv = 'C:\Users\Utilisateur\AppData\Local\Android\Sdk\platform-tools\adb.exe'
$cibleFireTv = 'ADRESSE_IP_DU_STICK:5555'
& $adbFireTv connect $cibleFireTv
& $adbFireTv -s $cibleFireTv install --no-streaming -r 'H:\Downloads\Movynex-1.0.12-FireTV-ARMv7-code21.apk'
```

L'option `-r` remplace la version installée en conservant ses données. Sur le Stick, cette méthode a installé la 1.0.7 (code 13) en conservant la date de première installation. Le partage Web de X-plore avait refusé l'accès aux dossiers avec une erreur 403 « Fonction Premium » ; la mise à jour via ADB a fonctionné.

Réveiller le Stick avant de contrôler le démarrage via ADB. En veille, Fire OS peut refuser le démarrage du service d’indexation si l’activité est ouverte en arrière-plan.

### Limite connue de Gradle dans l'environnement Codex Windows

Le 12 septembre 2026, plusieurs lancements avec le runtime Android Studio, avec et sans daemon, puis dans un processus Windows séparé, ont tous échoué avec `Unable to establish loopback connection`. La trace montre un échec dans `java.nio.channels.Selector.open` pendant la connexion au daemon Gradle, avant la configuration et la compilation du projet. Ce résultat ne constitue donc pas une erreur de compilation du code Movynex.

Procédure à suivre dans une nouvelle conversation :

1. Vérifier une fois le diagnostic avec `--stacktrace`.
2. Si la cause est `Invalid argument: connect` dans `UnixDomainSockets.connect0`, affecter un répertoire court dans `dist/` aux sockets Unix temporaires de Java pour la commande de compilation en cours.
3. Relancer les commandes Gradle documentées. En cas d'échec persistant, utiliser GitHub Actions pour les tests et les compilations de validation. Les APK préconfigurées avec les valeurs OAuth de `local.properties` se construisent localement.

Le 12 novembre 2026, le sélecteur Java et Gradle ont démarré avec ce réglage dans l'environnement de la commande. Les fichiers Gradle et l'installation Java ont été conservés.

```powershell
$socketDir = (New-Item -ItemType Directory -Force 'dist/tv-preview/sock').FullName
$env:JAVA_TOOL_OPTIONS = (($env:JAVA_TOOL_OPTIONS, "-Djdk.net.unixdomain.tmpdir=$socketDir" | Where-Object { $_ }) -join ' ')
```

Voir la propriété `jdk.net.unixdomain.tmpdir` dans la [documentation Java](https://docs.oracle.com/en/java/javase/16/core/java-core-libraries-developer-guide.pdf).

Le 12 septembre 2026, le nouveau `strings.xml` français a ainsi été compilé avec succès directement par `aapt2` 35.0.0. Les tests Gradle et les assemblages debug/release ont ensuite réussi dans GitHub Actions n°14.

## Construction recommandée avec GitHub Actions

La méthode de référence est le workflow **Android Build & Test** :

1. Vérifier que les six secrets GitHub nécessaires sont configurés.
2. Modifier `versionCode` et `versionName` dans `app/build.gradle.kts` si une nouvelle version est préparée.
3. Exécuter les tests localement lorsque possible.
4. Si la compilation locale est bloquée par l'environnement Codex, pousser les changements sur une branche dédiée et ouvrir une pull request vers `main` pour exécuter les tests et construire l'APK debug. Sur une pull request, les étapes de signature et de release sont volontairement ignorées.
5. Attendre la réussite de cette validation avant toute livraison.
6. Après accord explicite de l'utilisateur, intégrer ou pousser la modification applicative sur `main`. Ce push relance le workflow, cette fois avec la release ARM64 signée.
7. Télécharger l'artefact `movynex-arm64-release-apk`.
8. Extraire `app-arm64-v8a-release.apk`, vérifier son identité et sa signature, puis seulement le renommer pour la livraison.

Le bouton **Run workflow** (`workflow_dispatch`) peut aussi lancer la construction sur une branche distante existante. Il ne transmet pas le contenu du poste local : le commit à tester doit déjà avoir été poussé sur la branche sélectionnée. Comme cette exécution n'est pas une pull request, elle lance également les étapes de release signée.

### Signature Cursed Crew des APK téléphone préconfigurées

Compiler la release téléphone localement avec les paramètres OAuth et retenir l'APK ARM64 non signée. Le programme local `dist/movynex-1.0.7-signature/DetachedApkSignature.java` prépare les données du bloc v2 depuis l'APK et le certificat public extrait d'une release Cursed Crew vérifiée. Le workflow ponctuel reprend `.github/workflows/android.yml` sur une branche temporaire issue de `origin/main` et signe uniquement ces données, figées avec leur empreinte SHA-256. Récupérer la signature, compléter le bloc v2 en local avec la commande `finish`, puis vérifier l'APK avec `apksigner` et `zipalign`. Supprimer la branche temporaire après vérification. L'APK préconfigurée et les paramètres OAuth restent sur le PC. Les livraisons sont consignées dans `progress.md`.

Le workflow utilise les six secrets suivants :

```text
TMDB_API_KEY
OMDB_API_KEY
CURSED_CREW_KEYSTORE_BASE64
CURSED_CREW_KEYSTORE_PASSWORD
CURSED_CREW_KEY_ALIAS
CURSED_CREW_KEY_PASSWORD
```

## Vérification et livraison d'une APK

Les chemins d’APK des anciennes versions cités dans ce document correspondent à leurs livraisons d’origine. Les anciennes APK locales ont été supprimées le 13 décembre 2026. Pour les contrôles de signature de la prochaine mise à jour, les deux APK signées de la 1.0.12 servent de référence.

Avant livraison, vérifier au minimum :

- package `com.cursedcrew.movynex` ;
- `versionCode` et `versionName` attendus ;
- libellé public `Movynex` ;
- présence exclusive de l'ABI distribuée `arm64-v8a` ;
- présence des clés TMDB et OMDb sans afficher leurs valeurs ;
- signature APK v2 avec le certificat Cursed Crew et son empreinte connue ;
- alignement ZIP valide avec `zipalign` ;
- absence des anciens visuels ZPlex ;
- fonctionnement de la connexion Drive et de la lecture vidéo.

Après la copie dans `H:\Downloads`, recalculer l'empreinte SHA-256 de la copie et vérifier qu'elle est strictement identique à celle de l'artefact contrôlé.

Pour calculer l'empreinte du fichier sous PowerShell :

```powershell
Get-FileHash -Algorithm SHA256 'chemin\vers\Movynex.apk'
```

Release 1.0.1 vérifiée :

- APK livrée : `H:\Downloads\Movynex-1.0.1.apk`
- Copie locale de travail : `F:\Developpement\zplex-android\dist\final-run-10\app-arm64-v8a-release.apk`
- Taille : `39 220 967` octets
- SHA-256 de l'APK : `647ADB0B00197E314AC4498C48B59EB0F500CFCAFD3788D444F58CC1D3F2A002`
- Workflow réussi : `https://github.com/Oks2199/zplex-android/actions/runs/34603761277`

Release 1.0.2 vérifiée et livrée :

- Commit : `302d08d`
- APK livrée : `H:\Downloads\Movynex-1.0.2.apk`
- Copie locale de l'artefact : `F:\Developpement\zplex-android\dist\run-34693277079-release\app-arm64-v8a-release.apk`
- Taille : `39 229 703` octets
- SHA-256 de l'APK : `06F528A76197C0BA38C13A53447B5B94EBD969D2C0D1DAEF4EAE9D0B5BC2B57A`
- Package : `com.cursedcrew.movynex`
- Version : `versionCode = 6`, `versionName = 1.0.2`
- Libellé : `Movynex`
- Architecture : `arm64-v8a`
- Signature : certificat Cursed Crew attendu, empreinte `88bc4c54789d5bc00a921425ea7a92e2d66aa72c29d37d25c63e9cb242b76832`
- Tests unitaires, APK debug et release signée réussis : `https://github.com/Oks2199/zplex-android/actions/runs/34693277079`
- Les six secrets GitHub requis ont été confirmés comme configurés, sans lire ni afficher leurs valeurs.

Release 1.0.3 vérifiée et livrée :

- Commit applicatif livré : `2fae67b`
- APK livrée : `H:\Downloads\Movynex-1.0.3.apk`
- Copie locale de l'artefact : `F:\Developpement\zplex-android\dist\run-34718793281-release\app-arm64-v8a-release.apk`
- Taille : `39 270 935` octets
- SHA-256 de l'APK : `58A315F0930B2491DF9F81DAA26406484E492240DBC2ADE486B9B3E214BD26A3`
- Package : `com.cursedcrew.movynex`
- Version : `versionCode = 7`, `versionName = 1.0.3`
- Libellé : `Movynex`
- Architecture exclusive : `arm64-v8a`
- Signature : certificat Cursed Crew attendu, empreinte `88bc4c54789d5bc00a921425ea7a92e2d66aa72c29d37d25c63e9cb242b76832`
- Les clés TMDB et OMDb sont bien présentes dans la release ; leurs valeurs n'ont pas été affichées.
- Tests unitaires, APK debug et release signée réussis : `https://github.com/Oks2199/zplex-android/actions/runs/34718793281`
- La copie livrée possède exactement la même empreinte SHA-256 que l'artefact vérifié.

Release 1.0.4 vérifiée et livrée :

- Commit applicatif livré : `16f1c55`
- Pull request de validation : [n°1](https://github.com/Oks2199/zplex-android/pull/1), fusionnée après réussite de GitHub Actions n°15
- APK livrée : `H:\Downloads\Movynex-1.0.4.apk`
- Copie locale de l'artefact : `F:\Developpement\zplex-android\dist\run-34755317919-release\app-arm64-v8a-release.apk`
- Taille : `39 281 563` octets
- SHA-256 de l'APK : `B04F1809D6D715D79A2013C0F907B88923902E7262584DC5D71CC9F63D2E01D7`
- Package : `com.cursedcrew.movynex`
- Version : `versionCode = 8`, `versionName = 1.0.4`
- Libellé : `Movynex`
- Architecture exclusive : `arm64-v8a`
- Signature : certificat Cursed Crew attendu, empreinte `88bc4c54789d5bc00a921425ea7a92e2d66aa72c29d37d25c63e9cb242b76832`
- Les clés TMDB et OMDb sont bien présentes dans la release ; leurs valeurs n'ont pas été affichées.
- Tests unitaires, APK debug et release signée réussis : `https://github.com/Oks2199/zplex-android/actions/runs/34755317919`
- La copie livrée possède exactement la même empreinte SHA-256 que l'artefact vérifié.

Release 1.0.5 vérifiée et livrée :

- Commit applicatif livré : `df231c0`
- Pull request de validation technique : [n°2](https://github.com/Oks2199/zplex-android/pull/2), fusionnée au commit `7447e33`
- APK livrée : `H:\Downloads\Movynex-1.0.5.apk`
- Copie locale de l'artefact : `F:\Developpement\zplex-android\dist\run-34760256778-release\app-arm64-v8a-release.apk`
- Taille : `39 285 591` octets
- SHA-256 de l'APK : `BD0742C08C5FA14A5C3B6419A8DB11F1E7D259F215F3D6F4E0B0A3C651DD6CC8`
- Package : `com.cursedcrew.movynex`
- Version : `versionCode = 9`, `versionName = 1.0.5`
- Libellé : `Movynex`
- Architecture exclusive : `arm64-v8a`
- Signature : certificat Cursed Crew attendu, empreinte `88bc4c54789d5bc00a921425ea7a92e2d66aa72c29d37d25c63e9cb242b76832`
- Les clés TMDB et OMDb sont bien présentes dans la release ; leurs valeurs n'ont pas été affichées.
- Tests unitaires, APK debug et release signée réussis : `https://github.com/Oks2199/zplex-android/actions/runs/34760256778`
- La copie livrée possède exactement la même empreinte SHA-256 que l'artefact vérifié.

Release 1.0.6 vérifiée et livrée :

- Commit applicatif livré : `fdf4e01`
- Pull request de validation : [n°3](https://github.com/Oks2199/zplex-android/pull/3), fusionnée après réussite de GitHub Actions n°21
- APK livrée : `H:\Downloads\Movynex-1.0.6.apk`
- Copie locale de l'artefact : `F:\Developpement\zplex-android\dist\run-34784568126-release\app-arm64-v8a-release.apk`
- Taille : `39 328 401` octets
- SHA-256 de l'APK : `A7ECD57F9DDA9D0AA9A8737ED0BE540405F37BC8839EAB70384105E70951C971`
- Package : `com.cursedcrew.movynex`
- Version : `versionCode = 10`, `versionName = 1.0.6`
- Libellé : `Movynex`
- Architecture exclusive : `arm64-v8a`
- Signature APK v2 : certificat Cursed Crew attendu, empreinte `88bc4c54789d5bc00a921425ea7a92e2d66aa72c29d37d25c63e9cb242b76832`
- Les clés TMDB et OMDb sont bien présentes dans la release ; leurs valeurs n'ont pas été affichées.
- Alignement ZIP vérifié avec `zipalign`.
- Tests unitaires, APK debug et release signée réussis : `https://github.com/Oks2199/zplex-android/actions/runs/34784568126`
- La copie livrée possède exactement la même empreinte SHA-256 que l'artefact vérifié.
- Installation sur le téléphone et fonctionnement général de la version 1.0.6 confirmés par l'utilisateur le 14 septembre 2026.

Le dossier `dist/` est local, non versionné et ne doit pas être ajouté à Git.

## Google Cloud et OAuth

Configuration à conserver :

- Projet Google Cloud : **Movynex Personal**
- Marque/application OAuth : **Movynex**
- Client OAuth : **Movynex Android**
- Type de client : application de bureau
- Google Drive API : activée
- Audience : externe
- Statut de publication : **In production**
- Scopes : `https://www.googleapis.com/auth/drive.readonly` et `https://www.googleapis.com/auth/drive.appdata`. Le second a été ajouté dans Google Auth Platform le 12 novembre 2026.
- URI de redirection : `http://127.0.0.1:53682/`
- Domaine autorisé pour Google Sites : `google.com`

Liens utiles :

- Console Google Cloud : `https://console.cloud.google.com/`
- Configuration OAuth : **Google Auth Platform** → Branding, Audience, Clients et Data Access
- Éditeur Google Sites utilisé : `https://sites.google.com/u/0/?ec=wgc-sites-%5Bmodule%5D-goto`
- Documentation officielle sur l'audience : `https://support.google.com/cloud/answer/15549945`

Le statut **In production** évite l'expiration automatique des jetons après sept jours qui s'applique au mode Testing avec un scope Drive. Une autorisation créée auparavant en mode Testing peut encore expirer ; il suffit alors de reconnecter le compte une fois. L'application n'étant pas vérifiée publiquement, Google peut afficher un avertissement et applique un plafond de 100 nouveaux utilisateurs, ce qui convient à l'usage familial prévu.

Le projet et le client OAuth existants ont été renommés, pas remplacés. Révoquer l'ancien accès dans le compte Google révoquerait donc aussi l'autorisation utilisée par Movynex et imposerait une reconnexion. Ne le faire que pour déconnecter volontairement l'application.

## Site Google Sites

Le site public créé pour l'identité et les informations OAuth est :

- Accueil : `https://sites.google.com/view/movynex/home`
- Politique de confidentialité : `https://sites.google.com/view/movynex/privacy-policy`
- Conditions d'utilisation : `https://sites.google.com/view/movynex/terms-of-service`

Le titre public est **Movynex**. Il a remplacé l'ancien titre **Nothing - Void Lords**. Ces pages et leurs liens doivent rester publiquement accessibles tant qu'elles sont déclarées dans Google Auth Platform.

## Procédure de connexion Google dans l'application

La version 1.0.7 utilise l'écran **Réglages → Connexion Google Drive** sur téléphone et Fire TV. **Connecter Google Drive** ouvre le navigateur système. Après autorisation, le navigateur affiche une page locale Movynex qui invite à revenir dans l'application. Sélectionner ensuite les dossiers Films et Séries et lancer l'indexation.

Les clés facultatives `MOVYNEX_DRIVE_CLIENT_ID` et `MOVYNEX_DRIVE_CLIENT_SECRET` dans `local.properties` préconfigurent une APK locale privée. Elles doivent être renseignées ensemble. Avec les deux valeurs vides, l'écran permet de configurer le client dans l'application. Les builds GitHub Actions utilisent ce mode. Les identifiants personnels du compte se saisissent chez Google.

Avant d'ouvrir le navigateur, Movynex écoute `127.0.0.1:53682` pour la tentative en cours. Il vérifie le paramètre `state` et échange le code avec PKCE S256. L'écoute se termine à réception d'une réponse valide, à l'annulation ou à l'expiration de la tentative. La session est enregistrée en une opération DataStore avec les clés historiques. Les APK des codes 12 et 13 demandent les deux scopes. Une connexion existante sans `drive.appdata` peut être étendue depuis **Réglages → Synchronisation du profil** avec le client stocké et le même compte Google. L'enregistrement de la nouvelle session conserve les clés des dossiers.

Les identifiants et jetons sont conservés dans l'espace privé de l'application. Une mise à jour avec le même package et la même signature les conserve ; une désinstallation les efface.

## Accès Drive et stockage

- `drive.readonly` permet de lister et lire les médias. `drive.appdata` autorise l'écriture dans l'espace Drive privé de Movynex.
- Les téléchargements hors ligne sont enregistrés dans le stockage interne privé, dans `movynex-downloads`.
- Désinstaller l'application supprime ses réglages, bases locales et téléchargements.
- Les vidéos distantes doivent continuer à être lues par le lecteur OAuth direct.

## Profil partagé

Le téléphone initialise le profil avec Ma liste et les progressions disponibles. L'initialisation peut publier une liste vide. La TV attend le fichier du téléphone et applique l'état partagé dans une transaction Room au premier import. Les ajouts et retraits suivants ainsi que la progression sont synchronisés dans les deux sens. Le contrôle de compte utilise l'identifiant de permission de Google Drive et protège un profil déjà associé à un compte.

Dans `appDataFolder`, le fichier initial est `movynex-profile-v1.json`. Chaque installation qui modifie le profil conserve son propre document de changements. Les révisions par titre ou épisode et les suppressions explicites permettent une fusion déterministe entre appareils. Room version 4 ajoute `profile_sync_state` avec une migration additive depuis la version 3. WorkManager reprend les synchronisations après une interruption réseau. Le profil contient les entrées de Ma liste, les positions de lecture et les références de fichiers Drive associées à ces lectures.

La sélection des dossiers Films et Séries, l'indexation de la Bibliothèque et le stockage des téléchargements restent propres à chaque appareil. Le profil partagé ne copie pas ces données.

Le badge « Vu » et la reprise s'appuient sur la progression locale ou reçue du profil. Une progression supérieure à 90 % sur une durée connue indique une lecture terminée. Les affiches de films portent le repère dans la Bibliothèque, Ma liste et les rangées correspondantes de l'accueil. Dans la liste d'une saison, chaque épisode porte son propre état.

Depuis la 1.0.9, la rangée « Continuer la lecture » lance directement l'épisode choisi. La reprise privilégie le fichier Drive exact quand il est toujours disponible, ou utilise une copie hors ligne correspondante. Un historique Drive ancien dépourvu de référence retrouve son épisode dans le dossier de la saison. Le lecteur charge chaque vidéo à sa propre position, ramenée au début pour un épisode terminé. La liste de saison reste accessible depuis la fiche de la série. Elle contient tous les épisodes, avec un en-tête qui défile avec la grille sur TV.

## Découverte sur l'accueil

La 1.0.8 conserve les tendances mondiales de la semaine sous forme de Top 10, les sorties cinéma en France et la rangée française générale de streaming. Les affiches au cinéma utilisent les dates de sortie en salles renvoyées pour la France. Le choix des plateformes est enregistré sur chaque appareil dans les préférences `home_discovery`, indépendamment du profil Drive. Movynex demande la liste des services français à TMDB, puis filtre les films et séries selon ce choix. Les deux rangées de streaming attribuent les données à JustWatch.

Les genres de l'accueil ouvrent des grilles paginées avec les filtres Tout, Films et Séries. Les films et séries utilisent leurs identifiants de genre TMDB respectifs. Lorsque TMDB ne définit pas de genre TV correspondant, Movynex utilise des mots-clés selon les métadonnées disponibles. Les rangées tendances, cinéma et streaming sont mises en cache une heure. Le cache des genres et du catalogue des plateformes dure un jour. Sur TV, les raccourcis se trouvent sous « À découvrir ».

## Cast depuis le téléphone

Les fiches de film et d’épisode, les cartes d’épisodes et la barre du lecteur ouvrent le même panneau **Caster sur un appareil** pour les fichiers Drive ou hors ligne. Le lecteur transmet la position actuelle ou la position enregistrée depuis une fiche. La session de cast direct appartient au lecteur du téléphone et s’arrête quand on quitte ce lecteur.

- Google Cast utilise le SDK Android Sender et le récepteur par défaut de Google. Le SDK 22.3.0 est compatible avec la configuration API 36 du projet. Le SDK 23.0.0 demande une version de MediaRouter qui requiert l’API de compilation 37 et AGP 9.1. [Intégration Google Cast](https://developers.google.com/cast/docs/android_sender/integrate)
- Le DLNA utilise la découverte SSDP et les commandes UPnP AVTransport. Le TV 6 apparaît dans la liste lorsqu’il s’annonce comme récepteur MediaRenderer et expose le service AVTransport. Le 1er décembre 2026, l’utilisateur a confirmé le cast d’une vidéo Google Drive depuis le téléphone sur le Décodeur TV 6 d’Orange avec la 1.0.12. Les essais détaillés et les validations restantes figurent dans le suivi du projet. [Suivi du projet](progress.md) · [Aide Orange](https://assistance.orange.fr/tv-decodeur/tous-les-decodeurs/installer-et-utiliser/multimedia-et-divertissement/acceder-aux-contenus-multimedias-de-votre-foyer-mediacenter/mediacenter-projeter-les-contenus-de-votre-mobile-sur-votre-tv_302819-838930)
- Le 2 décembre 2026, l’utilisateur a confirmé un essai réussi du cast depuis son téléphone vers une Xbox Series S.
- Le cast direct vers un Fire Stick sans Movynex TV reste à résoudre. Amazon Fling disposait d’un lecteur intégré à Fire TV. Amazon a arrêté ce service le 5 mars 2026 et a confirmé son retrait pour Fire OS 6 et les versions ultérieures. Son remplaçant, Matter Casting, exige une application réceptrice sur le Fire TV et une attestation propre à l’application émettrice. [Arrêt de Fling](https://community.amazondeveloper.com/t/amazon-fling-discontinuation-matter-casting-replacement/10339/3) · [Intégration Matter Casting](https://developer.amazon.com/docs/fire-tv/overview-of-matter-casting)
- Pour le cast direct, le téléphone sert un seul média pendant la session sur une URL aléatoire accessible uniquement à l’adresse du récepteur. Les requêtes HTTP par plages permettent l’avance sans téléchargement complet. Les requêtes vers Google Drive gardent le jeton OAuth sur le téléphone. [Téléchargement partiel Drive](https://developers.google.com/workspace/drive/api/guides/manage-downloads#partial_download)
- Depuis la 1.0.11, le relais utilise l’adresse IP numérique du récepteur pour éviter la résolution DNS inverse de NanoHTTPD. Le contrôleur DLNA prolonge le délai de chargement du flux, attend l’état `PLAYING` avant de chercher la position de reprise et traite l’erreur signalée par le récepteur.
- La préparation du relais pour un fichier Drive utilise `FileResponse` via Retrofit et Moshi. Depuis la 1.0.12, `@Keep` conserve ce modèle. Vérifier le modèle, ses champs et le type de réponse Retrofit dans le DEX de la release optimisée, car les tests unitaires Gradle s’exécutent avant la réduction R8.

## Conventions de nommage des médias

Films, directement dans le dossier choisi :

```text
Titre (Année) [TMDB_ID].mkv
Titre (Année) [TMDB_ID].mp4
```

Séries :

```text
Nom de la série (Année) [TMDB_ID]\Season 1\Nom - S01E01 - Titre.mkv
```

Les extensions de films reconnues sont actuellement `.mkv` et `.mp4` en minuscules. Un épisode doit contenir un motif `SxxExx`. Les fichiers doivent se trouver directement dans leur dossier de film ou de saison respectif.

## Identité graphique

- Icône : monogramme **M** bleu/violet sur fond `#15171D`. Les calques adaptatifs de la 1.0.8 appliquent un retrait de 9 % de chaque côté.
- Premier plan des icônes release : `app/src/main/res/mipmap-*/ic_launcher_foreground.png`
- Icônes debug et monochromes : variantes `ic_launcher_debug*`
- Mot-symbole de l'accueil : `app/src/main/res/drawable-nodpi/movynex_wordmark.png`
- La bannière TV est `app/src/fireTv/res/drawable-nodpi/movynex_tv_banner.png`, PNG opaque de 1 280 × 720 sur fond sombre. Le mot-symbole centré occupe 880 × 271 pixels, avec 200 pixels de marge de chaque côté. Le manifeste déclare cette ressource dans `android:banner`. Les attributs `android:icon` et `android:roundIcon` désignent le **M**.
- Le lanceur Amazon du Fire TV Stick 4K Max sous Fire OS 8 a affiché le **M** carré entouré de bandes latérales pour deux APK de test qui déclaraient le mot-symbole en bannière. Une de ces APK déclarait aussi le mot-symbole comme icône de l'activité. Le catalogue Amazon Appstore fournit sa propre image de tuile de 1 280 × 720. [Spécifications Amazon](https://developer.amazon.com/docs/app-submission/add-store-listing-information#fire-tv-assets)
- L'accueil affiche le mot-symbole ; les autres pages gardent leurs titres fonctionnels.

## Historique technique à connaître

- `cf609ce` corrige le `NumberFormatException` provoqué par les nombres décimaux avec une virgule sur un téléphone en français.
- `2013477` crée l'identité de release Movynex, le package et la signature.
- `c58bcd5` termine le nettoyage principal des éléments visibles ZPlex.
- `f50c471` restaure le lecteur OAuth direct qui démarre correctement les films.
- `5b51e09` ajoute l'icône au grand M et correspond au code de la release 1.0.1.
- `031be35` remet la documentation générale à jour sans reconstruire l'APK.

Branches de sauvegarde :

- `codex/oauth-restoration` conserve la restauration du lecteur direct.
- `codex/saf-migration`, commit `cd27201`, conserve l'expérience avec le sélecteur Android SAF.

La migration SAF a été abandonnée pour la release : le fournisseur Google Drive pouvait charger presque tout un MKV avant de permettre les recherches demandées par MPV, ce qui produisait plusieurs minutes d'écran noir. Ne pas la fusionner dans `main` sans une nouvelle solution testée sur le téléphone.

## Dette connue et précautions

- Le parcours de connexion 1.0.7 retire les journaux qui affichaient les identifiants OAuth et les jetons. La validation sur le Fire TV Stick et dans le navigateur du téléphone est suivie dans `progress.md`.
- Ne jamais afficher ou committer les valeurs de `local.properties`, des secrets GitHub ou des variables de signature.
- Ne pas modifier le package, la signature, les clés de stockage ou les bases locales sans migration.
- Ne pas annoncer une APK comme livrée ou testée sans avoir vérifié l'artefact correspondant.
- Ne pas remplacer le lecteur OAuth direct par SAF sans validation réelle du démarrage, de l'avance rapide et de la reprise sur une vidéo Drive.

## État à reprendre

La version livrée est Movynex 1.0.12, code 19 sur téléphone et code 21 sur Fire TV. Le cast DLNA d’une vidéo Drive est confirmé sur le Décodeur TV 6 d’Orange depuis le téléphone. Le cast depuis le téléphone a aussi été confirmé sur une Xbox Series S. Le code 21 est installé sur le Fire Stick, où la navigation et la reprise Drive ont été vérifiées. La livraison et les validations sont consignées dans `progress.md`.

## Historique des versions précédentes

La 1.0.9 reprend la lecture directe des épisodes et leur défilement sur TV introduits au commit `bfe40a5`, conserve le **M** de l'icône Fire TV et supprime le halo autour des onglets sélectionnés et ciblés.

La 1.0.7 ajoute l'interface TV, la connexion Drive via le navigateur, la synchronisation du profil et le badge « Vu ». Le 12 novembre 2026, l'utilisateur a confirmé son fonctionnement sur les deux appareils. La [pull request n°4](https://github.com/Oks2199/zplex-android/pull/4) a été fusionnée dans `main` au commit `a985779`.

La 1.0.6 a été intégrée à `main` au commit `fdf4e01`. Elle ajoute la séparation entre Bibliothèque et Ma liste, la navigation à trois boutons, l'accueil restructuré et le cadrage uniforme des affiches TMDB en `2:3`. Le 14 septembre 2026, l'utilisateur a confirmé le bon fonctionnement de cette mise à jour.

Lors de la livraison 1.0.3, les deux premières exécutions ont détecté des erreurs simples : GitHub Actions n°12 a échoué à cause d'un import `R` manquant dans `CastViewModel`, puis n°13 à cause d'une attente anglaise obsolète dans `ConverterUtilsTest`. Les commits `4643428` et `2fae67b` ont corrigé ces deux points. GitHub Actions n°14 a ensuite réussi l'intégralité des tests, la compilation debug et la release ARM64 signée.

Pour la 1.0.3, la demande de « nouvelle mise à jour » a été interprétée comme un accord de pousser directement sur `main` alors que Gradle était bloqué localement. Dans ce cas, la procédure actuelle consiste à valider d’abord une branche par pull request, puis à intégrer sur `main` après la réussite des tests et l’accord explicite de livraison.

L'artefact de GitHub Actions n°14 a été téléchargé dans `dist/run-34718793281-release/`. Son package, sa version 1.0.3/code 7, son libellé, son architecture ARM64 exclusive, la présence des clés API et sa signature Cursed Crew ont été vérifiés. Son SHA-256 est `58A315F0930B2491DF9F81DAA26406484E492240DBC2ADE486B9B3E214BD26A3`. La copie livrée `H:\Downloads\Movynex-1.0.3.apk` possède exactement la même empreinte. Le 13 septembre 2026, l'utilisateur a confirmé que la 1.0.3 installée fonctionne correctement.

Movynex demande les métadonnées TMDB en français (`fr-FR`) et les sorties pour la région France (`FR`). Le format interne `Season N` des dossiers Google Drive reste volontairement inchangé.

Un audit complet d'une éventuelle sélection de langue est conservé dans `LANGUAGE_AUDIT.md`. Le 12 septembre 2026, l'utilisateur a décidé de ne pas l'implémenter pour le moment, Movynex restant une application familiale en français. L'audit reste une référence si une version bilingue devient utile. Le passage français local a néanmoins supprimé les comparaisons avec les libellés anglais `Movies` et `TV Shows` ainsi que la conversion du texte de tri par `SortBy.valueOf()` dans `BrowseFragment` ; les libellés de genre et de tri viennent désormais des ressources et sont associés à leurs valeurs stables.

Pour actualiser les deux films déjà indexés après installation de la 1.0.4 : faire un appui long sur le compteur du cache API dans les réglages pour le réinitialiser, retirer les deux films de la bibliothèque par glissement, puis relancer l'analyse des médias. L'historique de lecture est stocké séparément.

La compilation AAPT2 de toutes les ressources Android de ce passage français réussit avec la version 35.0.0. `git diff --check` ne relève aucune erreur. La tentative locale des tests et de l'assemblage debug avec le JDK 17 s'arrête avant la configuration du projet sur la limite connue `Unable to establish loopback connection` ; la validation complète a donc été effectuée par GitHub Actions n°14.

Après validation de la 1.0.3, la capture du gestionnaire de fichiers Samsung a montré que le M de l'icône touchait visuellement les limites du masque rond. La 1.0.4 réduit exactement les calques de premier plan existants à 85 %, sans redessiner le monogramme, et les recentre sur leur canevas transparent. Elle concerne `ic_launcher_foreground.png`, `ic_launcher_debug_foreground.png` et `ic_launcher_debug_monochrome.png` dans les cinq dossiers de densité. AAPT2 35.0.0 compile ces ressources avec succès.

La 1.0.4 distingue la lecture réelle des disponibilités externes en France sur les fiches de films. TMDB fournit les dates de sortie françaises et les plateformes issues de JustWatch. Les dates sont mises en cache 30 jours avec la clé `movie_<id>_release_dates_FR`; les plateformes sont mises en cache 24 heures avec la clé `movie_<id>_watch_providers_FR`. Le bouton de remise à zéro du cache efface également ces entrées.

Sur une fiche film, la priorité prévue est : fichier Drive ou hors ligne (`Regarder` / `Continuer la lecture`), sortie cinéma française de type 2 ou 3 datant de 30 jours au plus (`Au cinéma`), plateforme unique (`Sur <plateforme>`), plusieurs plateformes, location, achat, puis indisponibilité. Une section séparée « Où voir ce film en France ? » détaille simultanément cinéma, streaming, location et achat et affiche l'attribution JustWatch avec un lien vers la page TMDB quand elle existe. Les films hors ligne peuvent être lus sans connexion Google Drive. La séparation structurelle entre « Bibliothèque » et « À voir » a été explicitement différée par l'utilisateur : aucune migration de base, aucun nouvel onglet et aucune nouvelle table ne font partie de ce chantier.

Les nouveaux tests unitaires couvrent la fenêtre cinéma, la fusion et le tri des plateformes et la priorité du fichier local/Drive. AAPT2 35.0.0 compile toutes les ressources modifiées. Comme attendu dans cet environnement, Gradle lancé avec le JDK 17 s'arrête avant la configuration du projet sur `Unable to establish loopback connection`. La pull request n°1 a toutefois validé les tests Kotlin et l'APK debug avec GitHub Actions n°15. Après fusion sur `main`, GitHub Actions n°16 a réussi les tests, l'APK debug et la release ARM64 signée. L'artefact final a été vérifié puis livré dans `H:\Downloads\Movynex-1.0.4.apk`.

La sélection Français / English / Système reste différée sans date. `LANGUAGE_AUDIT.md` doit être relu avant de reprendre ce chantier.

Le 13 septembre 2026, l'amélioration des fiches de séries a été implémentée sur la branche `codex/series-availability`, commit `b817a6b`, et validée par la pull request n°2. Le bouton de la fiche série affiche désormais « Saisons et épisodes » et reste toujours consacré à l'exploration complète, même lorsqu'aucun fichier n'est présent dans Movynex. La section de disponibilité générale de la série est placée après ce bouton, puis le raccourci vers la dernière saison.

Les plateformes françaises des séries proviennent de `GET /3/tv/{tv_id}/watch/providers`; celles de la saison consultée proviennent de `GET /3/tv/{tv_id}/season/{season_number}/watch/providers`. Les deux réponses sont filtrées sur `FR`, affichent streaming, location et achat avec l'attribution JustWatch et utilisent des caches de 24 heures nommés respectivement `tv_<id>_watch_providers_FR` et `tv_<id>_season_<numéro>_watch_providers_FR`. La remise à zéro globale du cache les efface déjà sans traitement supplémentaire.

La liste complète des saisons n'analyse pas tous les dossiers Drive à l'avance. Lorsqu'une saison est ouverte, le fonctionnement historique recherche uniquement son dossier `Season N`, associe les fichiers `SxxExx`, puis affiche un résumé exact du nombre d'épisodes présents sur le Drive et téléchargés. Chaque épisode porte désormais l'état « Téléchargé », « Sur le Drive » ou « Pas sur le Drive ». Un épisode sans fichier ouvre sa fiche informative sans exiger de connexion Google Drive ; seuls les épisodes possédant un fichier Drive ou local lancent MPV.

Cette évolution ne modifie ni Room, ni DataStore, ni OAuth, ni le format des dossiers Drive. Les tests ajoutés couvrent le filtrage français, le classement et la déduplication des plateformes, ainsi que les trois états d'un épisode. AAPT2 35.0.0 compile les ressources et `git diff --check` réussit. Gradle local reste bloqué avant configuration sur la limite connue `Unable to establish loopback connection`, mais GitHub Actions n°17 a réussi les tests unitaires et l'APK debug ARM64 sur la pull request n°2 : `https://github.com/Oks2199/zplex-android/actions/runs/34757127421`.

La pull request n°2 a ensuite été fusionnée dans `main` au commit applicatif `7447e33`. GitHub Actions n°18 a réussi les tests unitaires, l'APK debug et la release ARM64 signée : `https://github.com/Oks2199/zplex-android/actions/runs/34759881898`. Cette première construction d'intégration portait encore `versionName = 1.0.4` et `versionCode = 8` et n'a pas été livrée.

Le commit `df231c0` a ensuite préparé Movynex 1.0.5 avec `versionCode = 9`. GitHub Actions n°19 a réussi les tests unitaires, l'APK debug et la release ARM64 signée. L'APK a été vérifiée avec AAPT, `zipalign` et `apksigner`, puis copiée dans `H:\Downloads\Movynex-1.0.5.apk`. L'artefact et la copie livrée partagent l'empreinte SHA-256 `BD0742C08C5FA14A5C3B6419A8DB11F1E7D259F215F3D6F4E0B0A3C651DD6CC8`.

Le 13 septembre 2026, la séparation réelle de la Bibliothèque et de Ma liste a été implémentée sur la branche `codex/watchlist-navigation`, sans migration Room. Les tables historiques conservent une seule ligne par identifiant TMDB : `fileId != null` désigne la Bibliothèque Drive et `fileId == null` désigne Ma liste. Lorsqu'une indexation retrouve un média de Ma liste sur Drive, l'upsert existant lui attribue le fichier ou dossier Drive et le déplace automatiquement vers la Bibliothèque. Le nettoyage de l'indexeur est désormais limité aux lignes possédant un `fileId`, avec une protection supplémentaire testée contre la suppression d'une ligne de Ma liste.

La barre inférieure de cette branche contient Accueil, Bibliothèque et Ma liste. La recherche a été déplacée dans les barres supérieures de ces trois écrans ; elle s'ouvre comme un écran secondaire avec une flèche retour et sans barre inférieure. Les écrans Bibliothèque et Ma liste conservent chacun les sous-onglets Films et Séries. Sur une fiche, le bouton indique maintenant « Ajouter à ma liste », « Dans ma liste » ou « Dans la bibliothèque » et ne peut plus supprimer une ligne Drive. La déconnexion conserve la dernière Bibliothèque connue au lieu de transformer toutes ses lignes en éléments de Ma liste.

Un audit visuel effectué sur cette branche a relevé que les composants `item_watched.xml` et `item_media.xml` laissaient leur hauteur dépendre du ratio du fichier TMDB. Le cas observé opposait l'affiche française de Vaiana en `680 × 1020` (`2:3`) à celle de The Mandalorian and Grogu en `810 × 1080` (`3:4`). Le CDN `w342` conserve ce ratio d'origine. Les deux composants imposent désormais un cadre `2:3` avec `centerCrop`; les autres affiches fixes ont été harmonisées au même ratio et les usages de `fitXY` concernés ont été remplacés afin d'éviter toute déformation. Cette règle couvre l'accueil, « Continuer la lecture », la recherche, l'exploration, la Bibliothèque, Ma liste, les recommandations, la filmographie, les fiches et les saisons.

Les ressources de cette évolution compilent avec AAPT2 35.0.0 et la logique pure d'appartenance compile avec le compilateur Kotlin. La tentative locale avec le JDK 17 et `--stacktrace` rencontre encore la limite connue `Unable to establish loopback connection`. La validation distante et la livraison finale sont consignées ci-dessous avec la restructuration de l'accueil.

Le 13 septembre 2026, la page d'accueil a été restructurée localement sur `codex/watchlist-navigation`. Son ordre est désormais dynamique : bannière, Continuer la lecture, Sur votre Drive, Ma liste, séparateur À découvrir, Tendances de la semaine, Actuellement au cinéma et Disponibles en streaming en France. Les sections vides sont omises. Le ViewModel compose toutes les sources locales et distantes au lieu d'insérer Continuer la lecture à des positions dépendant d'un nombre fixe de lignes ; les contenus locaux restent donc affichables même si une requête TMDB échoue.

La bannière recherche d'abord, par date `modifiedTime`, un film ou une série de la Bibliothèque Drive dont les détails TMDB fournissent un `poster_path`. En l'absence de candidat Drive valable, elle choisit une sortie cinéma française avec le libellé « Au cinéma », puis un média disponible en streaming et affiche sa première plateforme française avec l'attribution JustWatch. Le contenu Drive porte aussi le libellé « Sur votre Drive ».

Sa présentation locale adopte désormais une grande affiche verticale `2:3` inspirée de Netflix. L'ancien arrière-plan horizontal flouté et la carte intérieure ont été supprimés. Un dégradé inférieur reçoit le libellé de disponibilité, le titre, le type, l'année, la note et un bouton « Voir la fiche ». La carte et le bouton conservent la navigation historique vers la fiche du média : aucun lancement direct ou ajout à Ma liste n'est simulé depuis la bannière.

Continuer la lecture ne conserve que les progressions strictement positives et au plus égales à 90 %, associées à une entrée Drive toujours indexée ou à un fichier hors ligne encore présent. Les médias de cette rangée sont exclus de Sur votre Drive. Les nouveaux historiques mémorisent le `fileId` exact et le booléen hors ligne du `PlaybackItem`, y compris pour l'épisode précis d'une série. La base historique `zplex_db.db` passe donc de la version 2 à la version 3 avec `MIGRATION_2_3`, qui ajoute les colonnes nullable `fileId` et non nullable `offline` sans supprimer l'historique existant. Les anciennes lignes sans ces informations continuent d'utiliser l'appartenance Drive ou la correspondance exacte d'un téléchargement hors ligne.

La rangée cinéma utilise maintenant `GET /3/movie/now_playing` avec `region=FR`. La rangée streaming remplace l'ancien appel trompeur à `GET /3/tv/on_the_air` par deux découvertes, film et série, filtrées avec `watch_region=FR` et `with_watch_monetization_types=flatrate|free|ads`, puis fusionnées par popularité. L'attribution JustWatch est affichée sous le titre de cette rangée. Les tendances utilisent `GET /3/trending/all/week` : elles sont mondiales, mais les métadonnées restent demandées en français, et ne sont jamais présentées comme spécifiquement françaises.

Pour cette restructuration, AAPT2 35.0.0 compile toutes les ressources et `HomePlaybackRules.kt` compile avec le compilateur Kotlin d'Android Studio. Une tentative Gradle avec le runtime Android Studio et `--stacktrace` s'arrête avant la configuration sur la limite connue `Unable to establish loopback connection`. La première exécution de la pull request n°3, GitHub Actions n°20, a détecté que les nouvelles actions globales exigeaient un identifiant sur la racine du graphe Navigation. Le commit `a106c1b` a ajouté `@+id/zplex_graph`; GitHub Actions n°21 a ensuite réussi les tests unitaires, la génération Room/KSP et l'APK debug.

La pull request n°3 a été fusionnée dans `main` au commit `fdf4e01`. GitHub Actions n°22 a réussi les tests unitaires, l'APK debug et la release ARM64 signée : `https://github.com/Oks2199/zplex-android/actions/runs/34784568126`. L'APK finale 1.0.6/code 10 a été contrôlée avec AAPT, `zipalign` et `apksigner`, puis copiée dans `H:\Downloads\Movynex-1.0.6.apk`. Son package, son libellé, son architecture ARM64 exclusive, les deux clés API injectées et la signature Cursed Crew sont conformes. L'artefact et la copie livrée partagent l'empreinte SHA-256 `A7ECD57F9DDA9D0AA9A8737ED0BE540405F37BC8839EAB70384105E70951C971`.
