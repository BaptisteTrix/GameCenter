# Mises à jour de GameHub

Le bouton **Mettre à jour** de l'accueil consulte la dernière release stable publique de
[BaptisteTrix/GameCenter](https://github.com/BaptisteTrix/GameCenter/releases).
Il télécharge uniquement l'asset APK versionné `GameHub-<versionCode>.apk`.
L'installation est proposée par Android, après vérification du package, du versionCode et de la signature.

## Première configuration (une seule fois)

Android exige que les APK successifs soient signés avec la même clé. Les APK debug issus
de runners éphémères ne garantissent pas une clé identique entre deux compilations.

- Utiliser une clé de signature Android durable, conservée en lieu sûr. Si une version
  déjà installée doit être mise à jour sans perdre ses données, utiliser sa clé d'origine.
- Dans GitHub : Settings → Secrets and variables → Actions → New repository secret,
  configurer les secrets suivants. Ne jamais déposer la clé ou ses mots de passe dans le dépôt.
  - `GAMEHUB_KEYSTORE_BASE64` : contenu du keystore encodé en Base64.
  - `GAMEHUB_STORE_PASSWORD` : mot de passe du keystore.
  - `GAMEHUB_KEY_ALIAS` : alias de la clé de signature.
  - `GAMEHUB_KEY_PASSWORD` : mot de passe de la clé.
- Garder une sauvegarde privée du keystore. La perte de la clé peut empêcher les mises à jour.

## Publier une version

1. Fusionner les modifications, augmenter `versionCode` et définir `versionName` dans
   `app/build.gradle.kts` (par exemple 3 et "0.3").
2. Sur GitHub : Actions → **Publish GameHub update** → **Run workflow**, sur la branche `main`.
   Le tag (par exemple `v0.3`) est créé automatiquement. Pousser ce tag à la main fonctionne aussi.
3. Le workflow **Publish GameHub update** construit, teste, signe et publie
   `GameHub-3.apk` dans une release GitHub stable.
4. Depuis GameHub, toucher **Mettre à jour**, puis **Télécharger** et **Installer**.
   Android peut demander d'autoriser GameHub comme source d'installation.

La première release de cette modification correspond à `v0.2`, `versionCode = 2`.
Si l'appli installée utilise une clé debug différente de la clé durable, le programme
refusera l'APK. Ne pas désinstaller l'appli sans avoir sauvegardé ses données :
la désinstallation efface les réglages enregistrés localement. Le bouton ne peut pas
télécharger les artefacts privés ou expirables de GitHub Actions en guise de release.
