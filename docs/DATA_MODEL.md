# 36Board : données enregistrées

> Version 1.16. Tout est dans l'espace privé de l'application. Rien n'est sauvegardé dans le cloud ni envoyé.

| Fichier | Contenu | Format |
|---|---|---|
| `files/user_dict.txt` | mots appris et enchaînements | texte, une entrée par ligne, tabulations |
| `files/blocked_words.txt` | mots bloqués | un mot par ligne, en minuscules |
| `shared_prefs/` | réglages, couleurs, emoji récents | XML d'Android, clés dans `data/Prefs.kt` |
| `assets/fr_dict.txt` | 150 047 mots et leur fréquence, triés par forme sans accent | dans l'APK, CC BY-SA 4.0 |
| `assets/licences.txt` | textes affichés dans « Sources et licences » | dans l'APK |

## `user_dict.txt`

```
V<TAB>2
W<TAB>mot<TAB>fois vu
B<TAB>mot d'avant<TAB>mot d'après<TAB>fois vu
```

- Première ligne `V 2` depuis la 1.16. **Sans elle, le fichier vient d'avant** : chaque mot y est ramené à au moins 2, car il servait déjà.
- Un mot sert à partir de 2 ; ajouté à la main, il reçoit d'emblée un poids plus fort.
- Limites : 4 000 mots, 6 000 mots d'avant, 40 suites par mot, 32 lettres par mot.
- Revenir à la 1.15 : elle ignore la ligne `V` et relit le reste.

## Règles d'écriture

Fichier `.tmp` complet, forcé sur le support, puis renommé. Un fichier présent mais illisible n'est jamais réécrit.
