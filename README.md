# LaPapeterie - ColonyLife

Citoyens MineColonies vivants : discussions par IA, memoire, affinite.

| | |
|---|---|
| Minecraft | 1.20.1 |
| Loader | Forge 47.x |
| Version | 1.0.2 |
| Auteurs | Bready |

## Installation

1. Installer Minecraft Forge 1.20.1 (47.x).
2. Télécharger `colonylife-1.0.2.jar` depuis la page [Releases](../../releases/latest).
3. Placer le jar dans le dossier `mods/` du client et du serveur.
4. Dépendances : MineColonies (obligatoire) ; MinePhone et Simple Voice Chat (optionnels). Une clé API Groq (gratuite) est nécessaire pour les discussions IA.

> Pour compiler, placer dans `libs/` les jars MineColonies, Structurize, BlockUI, Domum Ornamentum, MinePhone et Simple Voice Chat (non inclus dans le dépôt).

## Compiler depuis les sources

```
./gradlew build
```

Le jar est produit dans `build/libs/`. Java 17 requis.

## Licence

All Rights Reserved
