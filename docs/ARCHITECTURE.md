# 36Board : plan du code

> Version 1.16.

```
app/src/main/java/com/board36/app/
  engine/   aucune dépendance à Android : dictionnaire, propositions, tracés, mots appris
  ime/      le clavier : service de saisie et vues dessinées
  ui/       les réglages, en Compose
  data/     réglages enregistrés, instances partagées, protection Android 8
app/src/audit/   version d'essai seulement : écran d'essai et mesures, absents de la version livrée
```

## Du doigt au texte

| Étape | Qui | Fil |
|---|---|---|
| Appui, tracé, appui long | `KeyboardView` → `Board36Service` | principal |
| Texte en cours de frappe, souligné | `Board36Service` (`InputConnection`) | principal |
| Propositions | `Suggester.suggest` | arrière-plan ; un résultat périmé est jeté (`suggestionSeq`) |
| Mot tracé | `GestureDecoder.decode` | arrière-plan ; jeté si le champ a changé (`fieldSeq`) ; tracés et touches attendent leur tour dans une seule file (`turns`) |
| Apprentissage | `Board36Service.remember` → `UserDictionary` | principal, en mémoire |
| Enregistrement | `UserDictionary.save`, à la fermeture du clavier | arrière-plan |

## Vues

`InputRootView` porte une colonne : `SuggestionStripView`, puis `KeyboardView` ou `EmojiPanelView`. `PopupOverlayView` dessine par-dessus
l'aperçu des touches et les bulles d'accents. Chacune est une seule vue Android ; `ScreenReaderParts` en décrit les parties
(touches, mots, emoji) au lecteur d'écran, avec leurs actions.

## Propositions

Tous les mots du préfixe sont parcourus, les 40 meilleurs gardés, puis triés avec les mots personnels de confiance et l'enchaînement avec le
mot d'avant. Correction à l'espace : distance de frappe pondérée par les touches voisines ; un mot n'en remplace un autre que s'il est nettement
meilleur que le second (`AUTOCORRECT_MARGIN`), et jamais un mot connu. Une apostrophe oubliée (« lheure ») se retrouve en coupant le mot après une
élision possible, si la suite est un mot courant.

## Tracés

Méthode SHARK² : le tracé est ramené à un nombre fixe de points, comparé au chemin idéal de chaque mot commençant et finissant près des bonnes
touches, puis pondéré par la fréquence.

## Choix assumés

| Choix | Raison |
|---|---|
| Clavier dessiné, pas de Compose | ouverture immédiate, mémoire réduite |
| Dictionnaire en texte, lu au démarrage du service | 0,1 à 0,2 s sur un téléphone, hors du fil principal, et un fichier que chacun peut lire |
| Pas de plein écran en paysage | garder l'application visible |
| Une seule instance du dictionnaire personnel (`UserData`) | deux copies s'écrasaient l'une l'autre |
