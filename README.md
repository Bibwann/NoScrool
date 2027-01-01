# NoScrool

Appli Android perso qui limite le scroll dans Instagram, TikTok et YouTube sans bloquer les messages.

- **Quota par jour** : 60 scrolls et 30 min par défaut, communs aux trois applis. Le premier atteint bloque. La journée change à 4 h.
- **Vidéos des potes** : une vidéo ouverte depuis une conversation (Instagram, TikTok) ou un lien reçu sur WhatsApp, Messenger, Discord, Telegram, Signal, Snapchat ou SMS passe toujours, même quota épuisé et même la nuit. Au premier swipe vers la suivante, c'est du scroll.
- **Attente** de 8 s avant de commencer à scroller, avec « Non merci » en premier.
- **Coupure** de 15 min après 10 min d'affilée.
- **Nuit** : scroll bloqué de 22 h 30 à 7 h.
- **Pauses** : 3 par jour, de 5 à 15 min (5 max la nuit). Il faut donner une raison et attendre 10 s, puis 30 s, puis 60 s. La pause se ferme seule à la fin, ou 2 min après avoir quitté les applis.
- **Réglages** : plus strict s'applique tout de suite, plus souple le lendemain. Le jour d'installation, tout est libre.
- **Arrêt pénible** : pour éteindre l'appli, il faut vider un rouleau de 12 m au doigt (le chat rembobine si tu lâches), puis recopier une phrase. Le même écran apparaît si tu passes par les réglages d'Android pour la couper ou la désinstaller. Il y a toujours une sortie, et ça se décoche dans Réglages.
- **Surveillance** : si le téléphone éteint le blocage, une notification te prévient, et le temps passé dans les applis pendant ce temps est affiché.
- **Bilan santé** : analyse de tes 7 derniers jours et résumé des études, voir [docs/sante.md](docs/sante.md).

Dans YouTube, seuls les Shorts sont limités. Dans Instagram, les Reels, le fil d'accueil et Explorer (ces deux derniers se décochent). Les stories ne sont pas comptées, et leur rangée reste accessible quand le fil est bloqué.

Un scroll, c'est passer à la vidéo suivante, ou un coup de pouce dans un fil.

## Installer

Il faut Android 10 ou plus.

1. Télécharge `NoScrool.apk` depuis les [Releases](../../releases/latest) et ouvre-le.
2. Ouvre NoScrool, touche « Ouvrir Accessibilité » et active NoScrool.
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

Garde une copie de la clé et ne la mets jamais dans le dépôt, qui est public. Android refuse une mise à jour signée avec une autre clé : si tu la perds, il faudra désinstaller puis réinstaller l'appli, et tu perdras tes statistiques.

## Si la détection se trompe

Instagram, TikTok et YouTube changent leurs écrans sans prévenir. Dans Réglages, lance le diagnostic, passe par les écrans qui posent problème, puis copie le résultat. Il contient des identifiants techniques et le nom des onglets, pas les messages. Les règles à corriger sont dans [`Screen.kt`](core/src/main/kotlin/app/noscrool/core/Screen.kt).

## Ce qui n'est pas couvert

- Les sites web : TikTok, Instagram ou YouTube ouverts dans un navigateur ne sont pas bloqués.
- Instagram Lite. TikTok Lite est surveillé, mais sans avoir été essayé.
- Avancer la date du téléphone à la main donne le quota du lendemain. Changer de fuseau horaire, non : le nouveau ne compte qu'à la fin de la journée entamée.

## Vie privée

Le service d'accessibilité ne lit en détail que les trois applis surveillées ; pour les autres, il reçoit seulement leur nom quand elles s'ouvrent, et la place de leur fenêtre en écran partagé. Si l'arrêt pénible est activé, il regarde aussi dans les réglages d'Android si la page ouverte est celle qui éteint ou désinstalle NoScrool. Il enregistre des compteurs par jour sur le téléphone, jamais le contenu de l'écran. La seule connexion de l'appli va vers GitHub, pour les mises à jour.

## Développer

La direction artistique est décrite dans [docs/da.md](docs/da.md).

```sh
./gradlew :core:test :app:testDebugUnitTest   # tests
./gradlew :app:assembleDebug                  # APK de test
```

`core` contient toute la logique en Kotlin pur (règles, quotas, pauses, bilan). `app` contient le service d'accessibilité, l'écran de blocage, l'interface et la mise à jour, sans dépendance externe.
