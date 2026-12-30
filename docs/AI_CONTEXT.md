# 36Board : pour reprendre le projet

> Mis à jour le 30/12/2026, version 1.16. À lire en premier, par une personne comme par une IA.

## 1. En dix lignes

Clavier Android AZERTY français, en Kotlin, sans aucune permission réseau. Frappe, saisie gestuelle, propositions, correction,
emoji, thèmes, pavé de chiffres, lecteur d'écran. Interface en français seulement. Un module Gradle (`app`), aucune bibliothèque
en dehors d'AndroidX, de Compose (réglages seulement) et de Kotlin. Le clavier lui-même est dessiné au `Canvas`, sans Compose.

Android 8.0 (26) au minimum, cible 35. Licence propriétaire ; le dictionnaire reste sous CC BY-SA 4.0.

## 2. Règles à ne pas enfreindre

1. **Pas de permission réseau, pas de bibliothèque qui en ajoute une.** C'est la promesse de l'application.
2. Rien de ce qui est tapé dans un mot de passe, en navigation privée ou dans un champ sans propositions n'est appris ni journalisé.
3. Aucun texte de l'utilisateur dans un journal, un test ou un rapport.
4. Un mot vu une seule fois n'est pas « connu » : il ne se propose pas, et ne protège pas une faute de la correction.
5. Un fichier illisible n'est jamais réécrit : l'enregistrer effacerait ce qu'il contient.
6. Le dictionnaire (`fr_dict.txt`) reste un fichier séparé du code, avec ses auteurs cités dans l'application.
7. Toute partie dessinée qui réagit au doigt est aussi annoncée au lecteur d'écran (`ScreenReaderParts`).

## 3. Où chercher

| Pour changer | Fichier |
|---|---|
| ce que fait une touche, un geste, la barre d'espace, Entrée | `ime/Board36Service.kt` |
| les touches et leurs appuis longs, le pavé de chiffres | `ime/Layouts.kt` |
| le toucher, le dessin des touches | `ime/KeyboardView.kt` |
| les propositions, la correction à l'espace | `engine/Suggester.kt` |
| la reconnaissance des tracés | `engine/GestureDecoder.kt` |
| ce qui est appris | `Board36Service.remember`, `engine/UserDictionary.kt` |
| ce que dit le lecteur d'écran | `ime/ScreenReaderParts.kt` et les vues qui l'utilisent |
| la place sous le clavier | `ime/InputRootView.kt` |

Le plan : [ARCHITECTURE.md](ARCHITECTURE.md). Les fichiers : [DATA_MODEL.md](DATA_MODEL.md). Construire, essayer, publier : [RUNBOOK.md](RUNBOOK.md).

## 4. Pièges déjà payés

| Piège | Conséquence si on l'oublie |
|---|---|
| Le dictionnaire est trié par forme sans accent, pas par fréquence | s'arrêter aux premiers mots d'un préfixe oublie « et », « est », « pour » |
| Le tracé est décodé sur un autre fil | le mot peut arriver après un changement de champ (`fieldSeq`), ou après une touche tapée plus tard : tout passe par la file `turns` |
| Le dictionnaire vient de sous-titres | il contient des fautes (« jai », « quil ») : elles sont listées dans `Suggester.NOT_FRENCH` |
| « la-bas » se compose de deux mots français | le croire juste empêche de corriger : `FrenchDictionary.lacksAccents` |
| `android.graphics.Insets` n'est publique que depuis Android 10 | ne pas la citer dans un champ ou un constructeur : la vue s'ouvre dès Android 8 |
| La bande de propositions change sous le doigt | retenir le mot à l'appui, pas au lever |
| La position du curseur annoncée par l'application peut dater | avant de sélectionner pour effacer, la demander (`getExtractedText`) |
| Certaines applications n'ont pas de vrai champ de texte (`TYPE_NULL`) | envoyer de vraies touches (`rawKeys`) |
| Navigation par gestes : Android dessine deux boutons sous le clavier | leur place est annoncée dans `captionBar`, pas dans `navigationBars` |
| Android 14 et plus : une application ne lit plus le clavier choisi dans `Settings.Secure` | `InputMethodManager.currentInputMethodInfo` |
| Android 8.0 et 8.1 vident le cache d'après un numéro de dossier, périmé après « Effacer les données » | les réglages sont vidés à la mise à jour ; `CacheMarkers.dropStale` à chaque démarrage |
| Android 8 simulé tarde à annoncer la fenêtre du clavier aux outils | un essai qui ne la voit pas ne prouve pas que le clavier est absent : toucher l'écran |

## 5. Avant de dire « c'est fini »

1. Un test échoue avant la correction et passe après.
2. `./gradlew :app:testDebugUnitTest :app:lintDebug` : 221 tests, aucun échec, aucune erreur.
3. Essai à l'écran sur le plus ancien et le plus récent Android (26 et 35), avec la version `.audit`, jamais avec le clavier de tous les jours.
4. `README.md`, `docs/CHANGELOG.md` et la page à jour si l'utilisateur voit une différence.
5. Le compte rendu dit ce qui n'a pas été essayé.
