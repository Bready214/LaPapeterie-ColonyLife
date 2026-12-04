<div align="center">

# 🏘️ La Papeterie — ColonyLife

**Donnez vie à votre colonie MineColonies : des citoyens avec mémoire, personnalité, relations, conversations et interactions vocales.**

![Minecraft](https://img.shields.io/badge/Minecraft-1.20.1-62B47A)
![Forge](https://img.shields.io/badge/Forge-47.x-E04E14)
![Java](https://img.shields.io/badge/Java-17-007396)
![Version](https://img.shields.io/badge/version-1.1.0-6C5CE7)

</div>

---

## Sommaire

- [Fonctionnalités](#-fonctionnalités)
- [Installation](#-installation)
- [Prise en main](#-prise-en-main)
- [Commandes et configuration](#-commandes-et-configuration)
- [Confidentialité et données](#-confidentialité-et-données)
- [Compiler depuis les sources](#-compiler-depuis-les-sources)
- [La suite La Papeterie](#-la-suite-la-papeterie)
- [Crédits et licence](#-crédits-et-licence)

## ✨ Fonctionnalités

### 🧠 Des citoyens qui se souviennent
- Les habitants développent une **personnalité**, une mémoire des échanges et des affinités avec les joueurs et les autres citoyens.
- Les grades et rôles de MineColonies influencent les interactions.
- Les souvenirs et relations des citoyens sont sauvegardés dans le monde.

### 💬 Dialogues et vie de colonie
- Parlez aux citoyens avec l’interface de dialogue et le chat.
- Offrez des objets, demandez à un habitant de vous suivre ou de rester, et développez vos relations.
- Les citoyens peuvent se saluer, discuter entre eux et prendre part à des événements de groupe.
- Les événements peuvent inclure fêtes, réunions, veillées, ragots ou disputes.
- Le mod tient compte des demandes et besoins MineColonies pour déclencher des alertes.

### 🎙️ Voix et intégrations
- **Simple Voice Chat** permet de s’adresser aux habitants à la voix (intégration facultative).
- Une synthèse vocale client peut utiliser Piper lorsqu’il est installé, avec les voix Windows comme solution de repli.
- Avec **MinePhone**, les habitants peuvent être intégrés au téléphone, aux contacts, appels, SMS, alertes et MineGram.

## 📦 Installation

### Prérequis

| Composant | Requis ? | Utilisation |
|---|---|---|
| Minecraft | Oui | 1.20.1 |
| Minecraft Forge | Oui | 47.x |
| MineColonies | **Oui** | Les citoyens et colonies utilisés par le mod. |
| Clé d’API IA | Pour le service hébergé par défaut | Le mod utilise par défaut l’API Groq; une autre URL compatible peut être configurée. |
| Simple Voice Chat | Non | Entrée vocale des joueurs. |
| MinePhone | Non | Contacts, appels/SMS, alertes et fonctions MineGram. |

Les discussions IA envoient les messages à l’endpoint configuré. Configurez un service et une clé avant utilisation; une instance locale compatible peut être utilisée si elle est configurée.

### Étapes

1. Préparez Minecraft 1.20.1 avec Forge 47.x et installez **MineColonies** avec ses dépendances habituelles.
2. Téléchargez `colonylife-1.1.0.jar` depuis les [Releases](../../releases/latest).
3. Placez le JAR dans `mods/` côté serveur **et** sur les clients concernés.
4. Configurez l’endpoint IA et sa clé dans `config/colonylife-common.toml` avant d’utiliser les conversations.
5. (Facultatif) Ajoutez Simple Voice Chat et/ou MinePhone pour leurs intégrations respectives.

Pour une partie multijoueur, gardez les versions de Forge et des mods cohérentes entre serveur et clients.

## 🎮 Prise en main

1. Démarrez une colonie MineColonies et approchez-vous d’un citoyen.
2. Utilisez **Maj + clic droit** sur un habitant pour ouvrir le dialogue.
3. Configurez l’accès à l’IA; vérifiez l’état du service avec `/colonylife etat`.
4. Pour le vocal, installez Simple Voice Chat et parlez dans le groupe vocal de proximité.
5. Configurez Piper et les voix si vous souhaitez une synthèse vocale locale sur votre client; sans Piper, le mod peut utiliser les voix Windows disponibles.

## 💬 Commandes et configuration

### Commandes

#### Administration (permission 2 ou 3)

| Commande | Permission | Effet |
|---|---:|---|
| `/colonylife etat` | Joueur | Affiche l’endpoint, le modèle et l’état de configuration de la clé. |
| `/colonylife evenement` | 2 | Lance un événement dans une colonie appropriée. |
| `/colonylife evenement <type>` | 2 | Lance un événement (`fete`, `dispute`, `reunion`, `veillee`, `ragots`). |
| `/colonylife cle <clé>` | 3 | Configure la clé API. Ne partagez pas cette valeur dans le chat public. |
| `/colonylife modele <modèle>` | 3 | Choisit le modèle IA configuré. |
| `/colonylife annuaire` | Selon MinePhone | Ajoute des habitants aux contacts MinePhone lorsque les conditions du téléphone sont satisfaites. |

La commande `/colonylifevoix` est un test **client** des voix, et non une commande d’administration serveur.

### Configuration

Fichier : `config/colonylife-common.toml`.

| Option | Valeur initiale | Rôle |
|---|---|---|
| `ia.apiUrl` | API Groq compatible OpenAI | Endpoint de dialogue. |
| `ia.apiKey` | vide | Clé du service choisi. |
| `ia.modele` | `qwen/qwen3.8-27b` | Modèle de dialogue. |
| `ia.sttUrl` / `ia.sttModele` | service de transcription | Endpoint et modèle de reconnaissance vocale. |
| `discussion.talkRadius` | 6 blocs | Distance de dialogue. |
| `discussion.hearRadius` | 16 blocs | Distance d’écoute des répliques. |
| `discussion.maxMemories` | 30 | Nombre maximal de souvenirs conservés par citoyen. |
| `discussion.cooldownTicks` | 20 ticks | Délai entre les messages d’un joueur et l’IA. |
| `vie.salutations` | activé | Salutations spontanées. |
| `vie.discussionsEntrePnj` | 25 % | Chance de discussion ambiante à chaque vérification. |
| `vie.naissances` | 20 % | Chance de naissance, sous réserve de place dans la colonie. |
| `evenements.intervalleMinutes` / `evenements.chance` | 8 min / 50 % | Fréquence et chance des événements. |
| `besoins.alertes` / `besoins.delaiMinutes` | activé / 5 min | Alertes de besoins persistants. |

Les options supplémentaires (MineGram, événements et besoins) sont détaillées dans le TOML généré par Forge. Les valeurs affichées correspondent aux valeurs par défaut du code.

## 🔐 Confidentialité et données

- Les conversations sont envoyées à l’API indiquée par `ia.apiUrl` pour générer les réponses; les requêtes vocales utilisent l’endpoint de transcription configuré.
- Vérifiez la politique de confidentialité et les conditions de votre fournisseur avant de transmettre du contenu.
- Ne publiez jamais votre clé API dans un dépôt, une capture d’écran ou un journal public. Le fichier `run/config/` est un environnement local de développement et ne doit pas être partagé avec des secrets.
- La mémoire des habitants est conservée dans les données du monde Minecraft.

## 🛠️ Compiler depuis les sources

Prérequis : **JDK 17**. Certaines bibliothèques de MineColonies et les dépendances utilisées pour lancer un client de développement ne sont pas fournies dans le dépôt. Consultez le `build.gradle` et placez les JAR de développement requis dans `libs/` avant compilation si Gradle les réclame.

```bash
# Windows
./gradlew.bat build

# Linux / macOS
./gradlew build
```

Le JAR est généré dans `build/libs/`.

## 🧩 La suite La Papeterie

La Papeterie est une suite de mods développée par **Bready**, en collaboration avec **Yahiito**. Les projets restent indépendants : leurs dépendances sont indiquées dans chaque dépôt.

| Mod | Auteur | Description |
|---|---|---|
| [La Papeterie - ArchitectureCraft](https://github.com/Bready214/LaPapeterie-ArchitectureCraft) | Bready | Portage 1.20.1 d'ArchitectureCraft : toits, colonnes, arches, fenêtres, escaliers… |
| [La Papeterie - Casino](https://github.com/Bready214/LaPapeterie-Casino) | Bready | Jetons de casino et caisse de change pour MineVegas Casino. |
| [La Papeterie - CinemaTV](https://github.com/Bready214/LaPapeterie-CinemaTV) | Bready | Écrans de cinéma et télévisions avec un OS intégré et un navigateur web. |
| [La Papeterie - ColonyLife](https://github.com/Bready214/LaPapeterie-ColonyLife) | Bready | Citoyens MineColonies vivants : discussions par IA, mémoire, affinité. |
| [La Papeterie - EarthHudFix](https://github.com/Bready214/LaPapeterie-EarthHudFix) | Bready | Masque les lignes de debug d'Earth Platform quand l'écran F3 est fermé. |
| [La Papeterie - Économie](https://github.com/Yahiito/LaPapeterie-Economie) | Yahiito | Euros, comptes bancaires, cartes bancaires avec code, distributeurs. |
| [La Papeterie - Electricity](https://github.com/Bready214/LaPapeterie-Electricity) | Bready | Électricité réaliste : volts, ampères, câbles, générateurs, batteries et machines. |
| [La Papeterie - EssentialsX](https://github.com/Yahiito/LaPapeterie-EssentialsX) | Yahiito | Commandes essentielles (téléportation, admin, chat, modération) avec rôles et permissions. |
| [La Papeterie - FlenixRoads](https://github.com/Bready214/LaPapeterie-FlenixRoads) | Bready | Portage 1.20.1 de FlenixRoads : routes à hauteur variable, peintures au sol, trottoirs. |
| [La Papeterie - MalisisDoors](https://github.com/Bready214/LaPapeterie-MalisisDoors) | Bready | Portage 1.20.1 de MalisisDoors : portes animées et coulissantes, rideaux, digicode… |
| [La Papeterie - MinePhone](https://github.com/Bready214/LaPapeterie-MinePhone) | Bready | Téléphones fonctionnels : carte SIM, appels, messages, photos, store d'applications, MineChats. |
| [La Papeterie - MTR](https://github.com/Yahiito/LaPapeterie-MTR) | Yahiito | Addon Minecraft Transit Railway : rails tout droit et rapides, styles de voie, rames, écrans et annonces de gare. |
| [La Papeterie - NoCraft](https://github.com/Yahiito/LaPapeterie-NoCraft) | Yahiito | Désactivation des recettes de craft en jeu, par recette ou par mod. |
| [La Papeterie - PersoManager](https://github.com/Bready214/LaPapeterie-PersoManager) | Bready | Création et personnalisation du personnage (taille, carrure, tête, couleur, nom RP). |
| [La Papeterie - Qualité](https://github.com/Yahiito/LaPapeterie-Qualite) | Yahiito | Un seul écran pour choisir la qualité des textures de chaque mod, de 16x16 à 512x512. |
| [La Papeterie - Véhicules](https://github.com/Yahiito/LaPapeterie-Vehicules) | Yahiito | Addon Immersive Vehicles : stations-service, radars, avis de contravention, cartes grises. |
| [La Papeterie - WorldGuard](https://github.com/Yahiito/LaPapeterie-WorldGuard) | Yahiito | Régions protégées avec flags, membres et règles pour chaque mod installé. |

## 📄 Crédits et licence

Mod développé par **Bready** pour la suite La Papeterie, autour de MineColonies.

Tous droits réservés.
