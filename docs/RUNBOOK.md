# 36Board : construire, essayer, publier

> Version 1.16.

## Construire

JDK 17 à 23 (celui d'Android Studio convient), Android SDK 35.

```
./gradlew :app:testDebugUnitTest     # 221 tests, environ 40 s
./gradlew :app:assembleAudit         # version d'essai, à côté de la vraie
./gradlew :app:assembleRelease       # version à livrer ; signée si keystore.properties est présent
```

## Essayer sans toucher au clavier de tous les jours

La version `audit` a son propre identifiant (`com.board36.app.audit`). Elle ajoute un écran avec un champ de saisie du type voulu :

```
adb install app/build/outputs/apk/audit/app-audit.apk
adb shell ime enable com.board36.app.audit/com.board36.app.ime.Board36Service
adb shell ime set com.board36.app.audit/com.board36.app.ime.Board36Service
adb shell am start -n com.board36.app.audit/com.board36.app.essai.ChampActivity --es champ telephone
```

Champs : `texte`, `minuscules`, `recherche`, `majuscules`, `secret`, `adresse`, `nombre`, `montant`, `pin`, `telephone`, `date`, `prive`, `touches`.
**`ime set` change le clavier de l'appareil** : sur un simulateur seulement.

Mesurer le moteur, sans écran ni changement de clavier, donc possible sur un vrai téléphone :

```
adb shell content call --uri content://com.board36.app.audit.mesures --method moteur
```

## Publier

1. Tests, puis essais à l'écran sur Android 8 et 15.
2. Monter `versionCode` et `versionName`, mettre à jour `docs/CHANGELOG.md`, le `README.md` et la page `docs/index.html`.
3. Construire la version signée, comparer sa signature à celle de la version précédente (`apksigner verify --print-certs`).
4. L'installer **par-dessus** l'ancienne sur un appareil : mots appris, mots bloqués et réglages toujours là.
5. Publier l'APK dans les versions GitHub, puis lire le résultat du contrôle s'il y en a un.

**Android 8** : avant d'installer la 1.16 par-dessus une version plus ancienne, redémarrer le téléphone. Sans cela, si « Effacer les données »
a déjà servi, Android peut remettre les réglages à zéro. La 1.16 empêche que cela se reproduise.

## Dépanner

| Ce qu'on voit | Cause | Que faire |
|---|---|---|
| La construction s'arrête sur un simple numéro | JDK trop récent pour Gradle 8.11.1 | `JAVA_HOME` vers un JDK 17 à 23 |
| « 36Board » absent de la liste des claviers | pas encore activé | Réglages de 36Board, « Activer le clavier » |
| Aucune proposition | réglage « Suggestions » coupé, mot de passe, ou champ qui les refuse | essayer dans une note |
| Un mot revient sans cesse | appris ou courant | appui long dessus dans la bande, « Bloquer » |
| Une faute n'est plus corrigée | mot appris | Dictionnaire personnel, « Supprimer » |
