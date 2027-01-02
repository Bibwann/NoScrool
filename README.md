# Scrouleau

Libre, gratuit, sans pub. S'appelait NoScrool jusqu'à la version 1.14.

![Scrouleau](fastlane/metadata/android/fr-FR/images/featureGraphic.png)

Appli Android qui limite le scroll dans Instagram, TikTok, YouTube, Snapchat, Facebook, X et une vingtaine d'autres, dans les applis comme dans le navigateur, sans bloquer les messages.

- **Quota par jour** : 60 scrolls et 30 min par défaut, communs à toutes les applis. Le premier atteint bloque. La journée change à 4 h.
- **Vidéos des potes** : une vidéo ouverte depuis une conversation (Instagram, TikTok) ou un lien reçu sur WhatsApp, Messenger, Discord, Telegram, Signal, Snapchat ou SMS passe toujours, même quota épuisé et même la nuit, pendant 10 min au plus. Au premier swipe vers la suivante, c'est du scroll.
- **Compteur** : un petit rouleau au bord de l'écran montre ce qu'il te reste pendant que tu scrolles.
- **Attente** de 8 s avant de commencer à scroller : un compte à rebours, puis ▶. Partir par les onglets ou le bouton retour compte comme renoncer.
- **Coupure** de 15 min après 10 min d'affilée.
- **Nuit** : scroll bloqué de 22 h 30 à 7 h.
- **Pauses** : 3 par jour, de 5 à 15 min (5 max la nuit). Il faut donner une raison et attendre 10 s, puis 30 s, puis 60 s. La pause se ferme seule à la fin, ou 2 min après avoir quitté les applis.
- **Réglages** : plus strict s'applique tout de suite. Plus souple demande de vider un rouleau au doigt, puis attend le lendemain. Pendant la demi-heure qui suit l'accord, tout est libre.
- **Arrêt pénible** : pour éteindre l'appli, il faut vider un rouleau de 12 m au doigt (le chat rembobine si tu lâches), puis recopier une phrase. Le même écran apparaît si tu passes par les réglages d'Android pour la couper ou la désinstaller. Il y a toujours une sortie, et ça se décoche dans Réglages.
- **Surveillance** : si le téléphone éteint le blocage, une notification te prévient, et le temps passé dans les applis pendant ce temps est affiché.
- **Bilan santé** : analyse de tes 7 derniers jours et résumé des études, voir [docs/sante.md](docs/sante.md).

Dans YouTube, seuls les Shorts sont limités. Instagram Lite est limité en entier : ses écrans ne se distinguent pas, donc ses messages se lisent dans l'appli normale ou sur le site. Dans Instagram, les Reels et Explorer (qui se décoche). Le fil d'accueil est libre, mais les Reels qui s'y glissent sont cachés ; on peut aussi le limiter en entier. Les stories ne sont pas comptées, et leur rangée reste accessible quand le fil est bloqué.

Les autres sont reconnues à leurs onglets et à la forme de leurs écrans :

| Applis | Ce qui est limité |
| --- | --- |
| Snapchat | Spotlight. Les chats, la caméra, les stories et la carte sont libres |
| Facebook, X, Threads, LinkedIn, Bluesky, Mastodon, Quora, VK, Weibo | le fil et les vidéos plein écran. Un post ouvert, un profil, les notifications et les messages sont libres |
| Reddit, Pinterest, Tumblr, 9GAG, Lemon8, RedNote, Imgur | pareil, et aussi les pages ouvertes depuis le fil, car elles en proposent d'autres sans fin |
| Kwai, Likee, Triller, Douyin | le fil de vidéos |
| Twitch, Bilibili, Dailymotion | seulement leur fil de vidéos verticales. Les directs et les vidéos longues sont libres |

Pour en ajouter une : une ligne dans [`TargetApp.kt`](core/src/main/kotlin/app/noscrool/core/TargetApp.kt), son paquet dans le manifeste, et son site dans [`Web.kt`](core/src/main/kotlin/app/noscrool/core/Web.kt).

Un scroll, c'est passer à la vidéo suivante, ou un coup de pouce dans un fil.

## Installer

Il faut Android 10 ou plus.

1. Télécharge `Scrouleau.apk` depuis les [Releases](../../releases/latest) et ouvre-le.
2. Ouvre Scrouleau, touche « Ouvrir Accessibilité », lis ce que l'appli regarde, accepte, puis active Scrouleau.
3. Si Android affiche « Paramètre restreint » : infos de l'appli, ⋮ en haut à droite, « Autoriser les paramètres restreints », puis recommence l'étape 2.
4. Dans Réglages, section Droits, touche « Donner » sur chaque ligne :

| Droit | Pourquoi |
| --- | --- |
| Accessibilité | voir quel écran est ouvert et poser le blocage |
| Batterie sans limite | éviter que le téléphone éteigne le blocage (fréquent sur Samsung, Xiaomi, Oppo, Huawei) |
| Temps d'utilisation | vérifier le vrai temps passé, même quand le blocage était éteint |
| Notifications (facultatif) | te prévenir si le blocage s'est éteint |
| Installer des applis (facultatif) | se mettre à jour tout seul |

La Protection avancée d'Android peut empêcher l'installation ou couper l'accès à l'accessibilité. Il faut la laisser désactivée.

## Mises à jour automatiques

Chaque push sur `main` lance [`release.yml`](.github/workflows/release.yml) : tests, compilation, signature, puis publication d'une Release. L'appli regarde deux fois par jour s'il y a une nouvelle version et l'installe. À partir d'Android 12 c'est normalement silencieux ; sinon une notification demande de confirmer.

À faire une fois, dans Settings > Secrets and variables > Actions du dépôt :

| Secret | Contenu |
| --- | --- |
| `KEYSTORE_BASE64` | la clé de signature encodée en base64 (`base64 -w0 noscrool.p12`) |
| `KEYSTORE_PASSWORD` | son mot de passe |

Ensuite, pour publier la première version : onglet Actions > « Publier l'appli » > Run workflow, en choisissant la branche `main`.

Garde une copie de la clé et ne la mets jamais dans le dépôt, qui est public. Android refuse une mise à jour signée avec une autre clé : si tu la perds, il faudra désinstaller puis réinstaller l'appli, et tu perdras tes statistiques.

## Si la détection se trompe

Ces applis changent leurs écrans sans prévenir. Dans Réglages, lance le diagnostic, passe par les écrans qui posent problème, puis copie le résultat. Il contient des identifiants techniques et le nom des onglets, pas les messages. Les règles à corriger sont dans [`Screen.kt`](core/src/main/kotlin/app/noscrool/core/Screen.kt).

Dans la version directe, sept touches sur le numéro de version ouvrent pour une heure un mode admin : il affiche l'écran reconnu et remet les compteurs à zéro. Il est provisoire et sera retiré.

## Ce qui n'est pas couvert

- Les essais avant chaque version se font sur de fausses applis qui imitent les vraies. Les vraies peuvent se comporter un peu autrement.
- Un navigateur absent de la [liste](core/src/main/kotlin/app/noscrool/core/Web.kt), ou un site épinglé à l'écran d'accueil, qui n'a pas de barre d'adresse.
- Dans un navigateur, les minutes sont comptées, les scrolls seulement si le site le laisse voir. La vidéo d'un pote y passe 3 min au maximum.
- Sur Android 12 et moins, ou sans connexion, avancer l'heure à la main puis redémarrer le téléphone donne le quota du lendemain. Sans redémarrer, ou en changeant de fuseau horaire, non.

## Vie privée

Aucune donnée ne quitte le téléphone : pas de compte, pas de serveur, pas de pub. Le service d'accessibilité ne lit en détail que les applis que tu as choisi de limiter, la barre d'adresse des navigateurs et, si l'arrêt pénible est activé, les pages des réglages d'Android qui éteignent ou désinstallent Scrouleau. Pour les autres applis, il reçoit seulement leur nom et la place de leur fenêtre. La seule connexion va vers GitHub, pour les mises à jour.

- [Confidentialité](docs/legal/confidentialite.md)
- [Mentions légales](docs/legal/mentions.md)
- [Licences des éléments utilisés](docs/legal/licences.md)

Scrouleau n'est pas un dispositif médical, et n'est lié à aucune des applis citées.

## Mettre en production

Il y a deux versions : `direct`, pour toi et tes potes, et `play`, conforme aux règles du Play Store. Les étapes, le droit et les formulaires sont dans [docs/mise-en-prod.md](docs/mise-en-prod.md).

## Développer

```sh
./gradlew check :app:lintPlayDebug     # tests et lint des deux versions
./gradlew :app:assembleDirectDebug    # APK de test
./gradlew :app:bundlePlayRelease      # fichier pour le Play Store
python3 tools/dessins/generer.py      # redessine le chat et l'icône
```

| Dossier | Contenu |
| --- | --- |
| `core` | toute la logique en Kotlin pur : règles, quotas, pauses, bilan |
| `app/src/main` | service d'accessibilité, écran de blocage, interface |
| `app/src/direct`, `app/src/play` | ce qui change d'une version à l'autre |
| `docs` | [mise en production](docs/mise-en-prod.md), [textes légaux](docs/legal), [sources santé](docs/sante.md), [direction artistique](docs/da.md) |
| `fastlane` | textes et images de la fiche Play Store |
| `tools/dessins` | générateurs des dessins |

L'appli n'a aucune dépendance externe. Chaque push est testé par [`ci.yml`](.github/workflows/ci.yml). Les changements sont listés dans [CHANGELOG.md](CHANGELOG.md).

## Auteur

[Bibwann](https://github.com/Bibwann) : l'idée, les choix et les tests. Code et dessins réalisés avec [Claude Code](https://claude.com/claude-code).

## Licence

Copyright 2026-2027 Bibwann. Logiciel libre sous [GPL-3.0](LICENSE) : le code, les textes et les dessins. Les polices et la bibliothèque Kotlin gardent [leur licence](docs/legal/licences.md).
