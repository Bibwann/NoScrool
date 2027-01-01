# NoScrool

Appli Android perso qui limite le scroll dans Instagram, TikTok et YouTube sans bloquer les messages.

- **Quota par jour** : 60 scrolls et 30 min par défaut, communs aux trois applis. Le premier atteint bloque. La journée change à 4 h.
- **Vidéos des potes** : une vidéo ouverte depuis une conversation (Instagram, TikTok) ou un lien reçu sur WhatsApp, Messenger, Discord, Telegram, Signal, Snapchat ou SMS passe toujours, même quota épuisé et même la nuit. Au premier swipe vers la suivante, c'est du scroll.
- **Attente** de 8 s avant de commencer à scroller, avec « Non merci » en premier.
- **Coupure** de 15 min après 10 min d'affilée.
- **Nuit** : scroll bloqué de 22 h 30 à 7 h.
- **Pauses** : 3 par jour, de 5 à 15 min (5 max la nuit). Il faut donner une raison et attendre 10 s, puis 30 s, puis 60 s. La pause se ferme seule à la fin, ou 2 min après avoir quitté les applis.
- **Réglages** : plus strict s'applique tout de suite, plus souple le lendemain. Le jour d'installation, tout est libre.
- **Bilan santé** : analyse de tes 7 derniers jours et résumé des études, voir [docs/sante.md](docs/sante.md).

Dans YouTube, seuls les Shorts sont limités. Dans Instagram, les Reels, le fil d'accueil et Explorer (ces deux derniers se décochent). Les stories ne sont pas comptées.

## Installer

Il faut Android 10 ou plus.

1. Télécharge `NoScrool.apk` depuis les [Releases](../../releases/latest) et ouvre-le.
2. Ouvre NoScrool, touche « Ouvrir Accessibilité » et active NoScrool.
3. Si Android affiche « Paramètre restreint » : infos de l'appli, ⋮ en haut à droite, « Autoriser les paramètres restreints », puis recommence l'étape 2.
4. Dans Réglages, section Mises à jour, touche « Autoriser ».
5. Sur Samsung, Xiaomi, Oppo ou Huawei : mets la batterie de l'appli sur « Sans restriction », sinon le système peut couper le blocage.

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

## Vie privée

Le service d'accessibilité ne lit en détail que les trois applis surveillées ; pour les autres, il reçoit seulement leur nom quand elles s'ouvrent. Il enregistre des compteurs par jour sur le téléphone, jamais le contenu de l'écran. La seule connexion de l'appli va vers GitHub, pour les mises à jour.

## Développer

```sh
./gradlew :core:test :app:testDebugUnitTest   # tests
./gradlew :app:assembleDebug                  # APK de test
```

`core` contient toute la logique en Kotlin pur (règles, quotas, pauses, bilan). `app` contient le service d'accessibilité, l'écran de blocage, l'interface et la mise à jour, sans dépendance externe.
