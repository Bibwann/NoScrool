# Direction artistique : le chat et le rouleau

Le scroll infini, c'est un chat qui a attrapé un rouleau de papier toilette : il tire, il tire, et il ne sait plus s'arrêter. Toute l'appli vient de cette image. Le rouleau du haut maigrit quand tu scrolles ; quand il est vide, il ne reste que le tube en carton et c'est fini pour aujourd'hui.

Le style vient des affiches de [Raymond Savignac](https://www.universalis.fr/encyclopedie/raymond-savignac/) : une idée par image, des aplats, un gag.

## Règles

- **Une image, une phrase.** Les écrans de blocage sont des affiches : le dessin est posé sur le sol, le texte est dans le sol.
- **Aplats seulement.** Pas de dégradé, pas d'ombre floue, pas de flou, pas d'emoji.
- **Pas de cartes.** Les pages sont une seule feuille qui pend du rouleau. Des perforations séparent les sections, et elles vont d'un bord à l'autre.
- **Le gros chiffre d'abord** : ce qu'il reste, pas ce qui a été perdu.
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
| Chat | `#141414` | `#8D93A9` |

La nuit, tous les chats sont gris. L'écran « Fermé pour la nuit » est toujours en version sombre, même si le téléphone est en clair. L'icône garde ses couleurs de jour.

## Lettres

- **Gasoek One** pour les titres d'affiche, le gros chiffre et le logo. Rien d'autre : à petite taille elle devient lourde.
- **Radio Canada** pour tout le reste, en deux graisses.

Les deux sont sous licence OFL, copies dans `app/src/main/assets/licences`.

Dans le logo, le premier « o » est un rouleau neuf, le deuxième un tube vide.

## Mouvement

- La feuille se déroule à l'ouverture et au changement d'onglet.
- Le rouleau maigrit quand le quota baisse, le chat cligne et suit la page des yeux.
- Sur les affiches, le dessin sort de derrière le sol puis bouge tout seul : la patte tire, la queue balance, les « Z » flottent.
- Le blocage s'affiche d'un coup. Seul le dessin est animé, jamais le texte ni les boutons.
- Si « Supprimer les animations » est activé dans le téléphone, tout est fixe.
