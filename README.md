# LaPapeterie - ColonyLife

Citoyens MineColonies vivants : discussions par IA, memoire, affinite.

| | |
|---|---|
| Minecraft | 1.20.1 |
| Loader | Forge 47.x |
| Version | 1.1.0 |
| Auteurs | Bready |

## Installation

1. Installer Minecraft Forge 1.20.1 (47.x).
2. Télécharger `colonylife-1.1.0.jar` depuis la page [Releases](../../releases/latest).
3. Placer le jar dans le dossier `mods/` du client et du serveur.
4. Dépendances : MineColonies (obligatoire) ; MinePhone 1.3.0+ et Simple Voice Chat (optionnels ; Voice Chat sert a parler aux habitants). Une clé API Groq (gratuite) est nécessaire pour les discussions IA.

> Pour compiler, placer dans `libs/` les jars MineColonies, Structurize, BlockUI, Domum Ornamentum, MinePhone et Simple Voice Chat (non inclus dans le dépôt).

## Compiler depuis les sources

```
./gradlew build
```

Le jar est produit dans `build/libs/`. Java 17 requis.

## Licence

All Rights Reserved

## Nouveautes 1.1.0

- On parle aux habitants avec Simple Voice Chat : dire leur prenom, ou les regarder a moins de 6 blocs ; une phrase adressee a la foule fait reagir tout le monde.
- « Suis-moi » : l'habitant suit le joueur s'il accepte (selon son grade et la relation).
- Grades de la mairie respectes (chef, officier, ami, neutre, hostile) ; chef et officiers recoivent tous les numeros.
- MinePhone : fiche entreprise des contacts (colonie, metier, lieu de travail) et habitants actifs sur MineGram.
- Deplacements plus naturels (arrets pour discuter, evenements avec les habitants proches).
