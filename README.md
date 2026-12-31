# Bullshit Blocker

App Android qui ferme les vidéos courtes dès qu'elles s'affichent, sans bloquer le reste des apps.

| Plateforme | Dans l'app | Dans le navigateur | Fiabilité attendue |
|---|---|---|---|
| YouTube Shorts | Lecteur Shorts et onglet Shorts | `youtube.com/shorts` | Bonne |
| Instagram Reels | Lecteur Reels et onglet Reels | `instagram.com/reel(s)` | Bonne |
| Fil Instagram | Remplacé par un écran fixe, sous les stories | Non | Bonne |
| Autres vidéos Instagram (profils, publications) | Recouvertes par un cache | Non | Moyenne |
| TikTok | Toute l'app (Lite et Douyin compris) | `tiktok.com` | Très bonne |
| Vidéos de X | Lecteur vidéo plein écran | `x.com/…/video/…` | Incertaine |
| X en entier (à activer) | Toute l'app | `x.com`, `twitter.com` | Très bonne |
| Snapchat Spotlight | Lecteur Spotlight | `snapchat.com/spotlight` | Incertaine |
| Facebook Reels | Onglet Reels seulement | `facebook.com/reel(s)` | Partielle |
| Likee, Kwai, Triller | Toute l'app | Sites correspondants | Incertaine |

La fiabilité est une estimation : à part Instagram Reels et les caches sur les vidéos Instagram, vus
sur un vrai téléphone, la détection n'a été testée que sur des apps factices reprenant les
identifiants des vraies.

Navigateurs reconnus : Chrome, Firefox, Brave, Edge, Samsung Internet, Opera, Vivaldi, DuckDuckGo.

## Installer

1. Installer l'APK, ouvrir l'app et toucher **Activer dans les réglages**.
2. Si le service est grisé (Android 13 et plus, app installée hors Play Store) : infos de l'app →
   ⋮ → **Autoriser les paramètres restreints**, puis réessayer.

À partir d'Android 17, la « Protection avancée » de Google interdit ce type de service. L'app ne
peut pas fonctionner tant que ce mode est activé.

## Comment ça marche

Un service d'accessibilité lit l'écran des apps bloquées. C'est la seule API Android qui distingue
les Reels du reste d'Instagram. Quand une vidéo courte est repérée :

1. un écran animé la recouvre aussitôt, avec une phrase différente à chaque fois ;
2. le service fait « retour », ce qui ramène à l'écran précédent de l'app ;
3. si la vidéo est toujours là après deux essais, ou si l'app ne contient que ça, il revient à
   l'écran d'accueil du téléphone.

### Le fil Instagram

Android ne montre à l'app que ce qui est déjà à l'écran : impossible de savoir à l'avance quelle
publication sera une vidéo. Plutôt que de courir après, le fil d'accueil est masqué en entier par un
écran qui ne bouge pas ([`HomeGuard`](app/src/main/kotlin/com/miizix/bullshitblocker/service/HomeGuard.kt)).
Il prend les gestes destinés au fil, qui ne défile donc plus. Tirer sur les stories le ferait quand même
défiler : dans ce cas, elles sont masquées aussi, le temps de remonter le fil tout en haut.

### Les autres vidéos Instagram

Dans les profils et les publications ouvertes, un cache recouvre chaque vidéo et laisse passer les
gestes. C'est aussi ce qui se passe dans le fil si on choisit de le garder. Les vidéos sont
reconnues à leur identifiant, à leur description ou, à partir d'Android 16, au fait qu'elles jouent.

Le fil appartient à une autre app, qui met quelques millisecondes à dire où il en est, et bien plus à
dire ce qu'il contient. Trois choses se passent donc en parallèle :

- [`FeedGuard`](app/src/main/kotlin/com/miizix/bullshitblocker/service/FeedGuard.kt) cherche les vidéos ;
- il suit aussi la position du fil, à partir d'une seule vue ;
- [`FeedCover`](app/src/main/kotlin/com/miizix/bullshitblocker/service/FeedCover.kt) dessine à chaque
  image, d'après [`CoverPlanner`](core/src/main/kotlin/com/miizix/bullshitblocker/core/CoverPlanner.kt).

Le principe : ce qui n'a pas encore été vérifié reste caché. En défilant vite, un voile couvre donc
aussi le bord des photos, le temps de s'assurer que ce ne sont pas des vidéos. `FeedSimulation`, dans
les tests, rejoue des défilements et compte les pixels de vidéo visibles.

**Vie privée.** L'app n'a pas la permission Internet. Android ne lui transmet que les événements des
apps cochées et des navigateurs, où seule la barre d'adresse est lue. Des autres apps, il ne regarde
que le nom et la place à l'écran, pour gérer l'écran partagé. Seuls les réglages et le
nombre de blocages sont enregistrés.

## Développer

```bash
./gradlew :core:test :app:assembleDebug
```

Il faut un JDK 17 ou plus et le SDK Android 37.1. L'APK est créé dans `app/build/outputs/apk/debug/`.

- `core` : règles de détection, en Kotlin pur, testées sans Android.
- `app` : service d'accessibilité, stockage et interface Compose.

### Une mise à jour d'app a cassé la détection ?

Tout ce qu'on sait des apps tierces est dans
[`Catalog.kt`](core/src/main/kotlin/com/miizix/bullshitblocker/core/Catalog.kt). Pour trouver les
nouveaux identifiants, toucher **Analyser un écran** dans l'app, ouvrir la vidéo qui passe et
attendre 15 secondes. Le rapport liste les vues de l'écran (identifiant, position, état), sans leurs
textes. Chercher celle qui couvre la vidéo et n'existe que pour elle.

### Changer les phrases ou la mascotte

Les phrases sont dans [`phrases.xml`](app/src/main/res/values/phrases.xml), le cerveau dans
[`brain.xml`](app/src/main/res/drawable/brain.xml).
