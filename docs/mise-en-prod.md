# Mise en production

État au 1er janvier 2027. Ce n'est pas un conseil juridique. Les pages de Google Play, de la CNIL, de l'ANSM et de Légifrance n'ont pas pu être ouvertes en entier pendant la rédaction : ce qui en vient repose sur des extraits de recherche et porte la mention **à relire**.

Il y a deux versions de l'appli, avec le même identifiant `app.noscrool`.

| | Version directe | Version Play Store |
| --- | --- | --- |
| Pour qui | toi et tes potes | tout le monde |
| Installation | `NoScrool.apk` depuis GitHub | Play Store |
| Mises à jour | l'appli les installe elle-même | le Play Store |
| Accès à internet | oui, GitHub seulement | non |
| Arrêt pénible | dans l'appli et dans les réglages d'Android | dans l'appli seulement |

Les différences viennent des règles de Google, pas d'un choix : voir [Ce que Google interdit](#ce-que-google-interdit). Pour passer d'une version à l'autre, il faut désinstaller, car le Play Store signe avec sa propre clé.

## Route 1 : toi et tes potes

- [x] Mettre le code sur la branche `main`.
- [ ] Ajouter les deux secrets de signature au dépôt (voir [README](../README.md#mises-à-jour-automatiques)).
- [ ] Lancer « Publier l'appli » dans l'onglet Actions, sur la branche `main` : ça crée la première version publique.
- [ ] Garder la clé et son mot de passe en deux endroits. Sans elle, plus de mise à jour possible.
- [ ] Déclarer l'appli à Google avant que la vérification arrive en France.

Depuis le 30 septembre 2026, Android refuse les applis de développeurs non vérifiés au Brésil, en Indonésie, à Singapour et en Thaïlande. Google annonce le reste du monde pour 2027 ([source](https://developer.android.com/developer-verification)). Sans déclaration, chaque téléphone devra passer par une procédure manuelle avec un jour d'attente.

Pour un usage entre potes, le compte à [distribution limitée](https://developer.android.com/developer-verification/guides/limited-distribution) suffit : gratuit, sans pièce d'identité, 50 appareils maximum. Il faut un compte Google avec la validation en deux étapes. On y déclare le nom `app.noscrool` et la clé de signature. On peut passer plus tard au compte complet, pas l'inverse.

## Route 2 : le Play Store

### Avant d'ouvrir le compte

- [ ] **Choisir un autre nom.** Une appli « NoScroll: Block Reels & Shorts » existe déjà sur le Play Store avec plus d'un million d'installations. Un nom presque identique, pour la même chose, expose à un refus ou à une réclamation. Piste qui colle aux dessins : « Fin du rouleau ». Vérifie-le sur le Play Store et sur les bases de marques [INPI](https://data.inpi.fr) et [EUIPO](https://euipo.europa.eu/eSearch/). Le nom se change dans `app/src/main/res/values/strings.xml`.
- [ ] **Créer une adresse mail dédiée.** Google l'affiche publiquement sur la fiche.
- [ ] **Tester sur de vrais téléphones** avec les vraies applis Instagram, TikTok et YouTube. Ça n'a été fait que sur de fausses applis.

### Le compte

- [ ] Créer un compte développeur personnel (25 $, une fois) avec une pièce d'identité.
- [ ] Déclarer si tu es un professionnel (« trader »). Obligatoire pour tous avant le 1er février 2027. Une appli gratuite, sans pub ni achat, éditée par un particulier correspond à « non-trader » : seuls ton mail et ton pays sont affichés. Si tu gagnes de l'argent avec, ton nom, ton adresse et ton téléphone le seront aussi. [À relire](https://support.google.com/googleplay/android-developer/answer/17594752).
- [ ] Faire un test fermé avec au moins 12 personnes pendant 14 jours d'affilée. Obligatoire pour un nouveau compte personnel. [À relire](https://support.google.com/googleplay/android-developer/answer/14151465).

### La fiche

Les textes et images sont prêts dans [`fastlane/metadata/android/fr-FR`](../fastlane/metadata/android/fr-FR).

- [ ] Envoyer le fichier `.aab`. Il est fabriqué à chaque push sur `main` : onglet Actions du dépôt, dernière publication, fichier `play-store`.
- [ ] Adresse de la politique de confidentialité : `https://github.com/bibwann/NoScrool/blob/main/docs/legal/confidentialite.md`. Elle ne marche qu'une fois le code sur `main`.
- [ ] Catégorie conseillée : Productivité. « Santé » attirerait plus de contrôles.

### Les formulaires

| Formulaire | Réponse |
| --- | --- |
| Sécurité des données | Aucune donnée collectée, aucune donnée partagée. Tout reste sur le téléphone. [À relire](https://support.google.com/googleplay/android-developer/answer/10787469) |
| API d'accessibilité | Ce n'est **pas** un outil d'accessibilité. Usage : reconnaître l'écran ouvert dans trois applis et trois sites, compter les défilements, afficher un écran de blocage. L'accord est demandé dans l'appli avant toute lecture. Une vidéo de cet écran est demandée. [À relire](https://support.google.com/googleplay/android-developer/answer/10964491) |
| Temps d'utilisation | Montrer le temps passé dans trois applis, et celui pendant lequel le blocage était éteint |
| Applis de santé | L'appli résume des études sur le temps d'écran et le sommeil : déclare une fonction de bien-être, pas médicale. La fiche contient déjà la phrase exigée. [À relire](https://support.google.com/googleplay/android-developer/answer/14738291) |
| Public visé | 18 ans et plus. En dessous, d'autres règles s'ajoutent |
| Publicité | Aucune |
| Classement du contenu | Aucun contenu sensible |

### Ce que Google interdit

- Se mettre à jour soi-même, ou demander le droit d'installer des applis pour ça ([à relire](https://support.google.com/googleplay/android-developer/answer/16559646)).
- Utiliser l'accessibilité pour empêcher de désactiver ou de désinstaller une appli, sauf contrôle parental ([à relire](https://support.google.com/googleplay/android-developer/answer/16585319)).
- Viser une version d'Android plus ancienne que la 36 (Android 16), depuis le 31 août 2026 ([source](https://developer.android.com/google/play/requirements/target-sdk)).

La version Play Store respecte ces trois points, et [un test](../app/src/testPlay/kotlin/app/noscrool/PlayRulesTest.kt) le vérifie à chaque modification. Le risque principal reste l'examen de l'accessibilité : Google peut demander des précisions, ou refuser.

## Le droit

| Sujet | Où on en est |
| --- | --- |
| Données personnelles (RGPD) | Rien n'est collecté. [Politique de confidentialité](legal/confidentialite.md) écrite, affichée dans l'appli, accord demandé avant lecture de l'écran. Les stats ne partent pas dans la sauvegarde en ligne. La [CNIL](https://www.cnil.fr/fr/recommandations-applications-mobiles) demande une information courte et claire (à relire) |
| Mentions légales | [Écrites](legal/mentions.md). Un particulier peut rester anonyme s'il donne son identité à son hébergeur, ici GitHub : vérifie que ton compte GitHub est à jour. Ne pas le faire est puni par la loi. [À relire](https://www.legifrance.gouv.fr/loda/article_lc/LEGIARTI000049568614) |
| Santé | L'appli ne diagnostique et ne traite rien. L'[ANSM](https://ansm.sante.fr/documents/reference/reglementation-relative-aux-dispositifs-medicaux-dm-et-aux-dispositifs-medicaux-de-diagnostic-in-vitro-dmdiv/logiciels-et-applications-mobiles-en-sante) ne classe pas le bien-être général comme dispositif médical (à relire). Ne promets jamais de soigner l'addiction, l'anxiété ou l'insomnie : c'est ce qui ferait basculer l'appli |
| Marques | Instagram, TikTok et YouTube sont cités sans leurs logos, avec une phrase qui dit qu'il n'y a aucun lien |
| Règles d'Instagram, TikTok et YouTube | L'appli ne modifie pas leurs applis, n'utilise pas tes identifiants et n'aspire aucun contenu. Leurs conditions n'ont pas été relues |
| Licences | Polices et bibliothèque Kotlin [créditées](legal/licences.md), textes complets fournis avec l'appli |
| Droit d'auteur | Tous droits réservés par défaut, voir [LICENSE](../LICENSE). Une licence libre est possible si tu le veux |
| Cybersécurité (Cyber Resilience Act) | Le règlement européen vise les produits mis sur le marché dans une activité commerciale. Une appli gratuite sans revenu ne devrait pas être concernée. À revoir si tu la fais payer |

Si tu passes un jour à la pub, au payant ou aux dons, reprends toute cette page : statut professionnel, mentions complètes, droit de la consommation et impôts s'ajoutent.

## Avant chaque version

- [ ] `./gradlew check :app:lintPlayDebug` passe.
- [ ] Essayer sur un vrai téléphone : Reels, TikTok, Shorts, vidéo d'un pote, messages, pause, arrêt.
- [ ] Compléter [CHANGELOG.md](../CHANGELOG.md).
- [ ] Si l'appli lit ou garde quelque chose de nouveau : changer d'abord la politique de confidentialité, puis redemander l'accord.
