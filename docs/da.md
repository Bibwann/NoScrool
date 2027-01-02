# Direction artistique : le chat et le rouleau

Le scroll infini, c'est un chat qui a attrapé un rouleau de papier toilette : il tire, il tire, et il ne sait plus s'arrêter. Toute l'appli vient de cette image. Le rouleau du haut maigrit quand tu scrolles ; quand il est vide, il ne reste que le tube en carton et c'est fini pour aujourd'hui.

Le style vient des affiches de [Raymond Savignac](https://www.universalis.fr/encyclopedie/raymond-savignac/) : une idée par image, des aplats, un gag.

## Règles

- **Peu de mots.** Un blocage montre le logo, sans texte. Les autres écrans pleins sont des affiches : le dessin est posé sur le sol, le texte est dans le sol.
- **Aplats seulement.** Pas de dégradé, pas d'ombre floue, pas de flou, pas d'emoji. Le volume vient d'un aplat plus foncé, d'un reflet plus clair et d'une ombre décalée sur le mur, lumière en haut à gauche.
- **Peu de détails, mais justes.** Reflets dans les yeux, grelot, tours de papier, gaufrage. Rien qui ne se voie pas à la taille d'un pouce.
- **Pas de cartes.** Les pages sont une seule feuille qui pend du rouleau. Des perforations séparent les sections, et elles vont d'un bord à l'autre. Une section peut être d'une autre matière (carton pour la pause, nuit pour la nuit), toujours d'un bord à l'autre.
- **Une vignette par rubrique**, sur un rond bleu découpé à la main, collée un peu de travers.
- **Chaque page a une fin**, avec le chat et un mot. C'est le contraire d'un fil infini.
- **Le gros chiffre d'abord** : ce qu'il reste, pas ce qui a été perdu.
- **Un chat kawaii.** Calico : une oreille noire, une oreille orange. Grosse tête ronde et petit corps, yeux bas et écartés avec deux reflets, joues roses, bouche minuscule.
- **Le chat ne gronde pas.** Il regarde, il attend, il dort. Le texte non plus : il dit ce qui se passe et quoi faire.
- **Les boutons disent ce qu'ils font.** Le choix calme est toujours plein et en premier.

## Couleurs

Définies dans `values/colors.xml` et `values-night/colors.xml`.

| Rôle | Jour | Nuit |
| --- | --- | --- |
| Mur | `#2F62D0` | `#14204A` |
| Sol | `#1F4AA6` | `#0B1330` |
| Papier | `#F5A8BC` | `#C27F93` |
| Carton | `#C99A63` | `#94703F` |
| Encre | `#141414` | `#141414` |
| Chat | `#FFF6EA` | `#D8CDC8` |
| Taches du chat | `#E9A25B` et `#3A3038` | `#BE8654` et `#2E2730` |
| Yeux et traits du chat | `#3B2A2E` | `#2A1F26` |
| Ombre sur le mur | `#2856BA` | `#0F193C` |

La nuit, tous les chats sont gris. L'écran « Fermé pour la nuit » est toujours en version sombre, même si le téléphone est en clair. L'icône garde ses couleurs de jour.

## Lettres

- **Gasoek One** pour les titres d'affiche, le gros chiffre et le logo. Rien d'autre : à petite taille elle devient lourde.
- **Radio Canada** pour tout le reste, en deux graisses.

Les deux sont sous licence OFL, copies dans `app/src/main/assets/licences`.

Dans le logo, le premier « o » est un rouleau neuf, le deuxième un tube vide.

## Mouvement

- La feuille se déroule à l'ouverture et au changement d'onglet.
- Le rouleau maigrit quand le quota baisse et tourne avec la page. Le chat cligne, suit la page des yeux, et se cache si on le touche.
- Les vignettes se recollent d'un coup sec, les barres s'allongent.
- Sur les affiches, le dessin sort de derrière le sol puis bouge tout seul : la patte tire, la queue balance, les « Z » flottent.
- Le blocage s'affiche d'un coup. Seul le dessin est animé, jamais le texte ni les boutons.
- Si « Supprimer les animations » est activé dans le téléphone, tout est fixe.

## Modifier un dessin

Les formes sont dans `tools/dessins/formes.py`. `generer.py` écrit les fichiers de l'appli, `fiche.py` les images du Play Store.
