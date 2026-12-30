# Bullshit Blocker

App Android qui ferme les vidéos courtes dès qu'elles s'affichent, sans bloquer le reste des apps.

| Plateforme | Dans l'app | Dans le navigateur | Fiabilité attendue |
|---|---|---|---|
| YouTube Shorts | Lecteur Shorts et onglet Shorts | `youtube.com/shorts` | Bonne |
| Instagram Reels | Lecteur Reels et onglet Reels | `instagram.com/reel(s)` | Bonne |
| TikTok | Toute l'app (Lite et Douyin compris) | `tiktok.com` | Très bonne |
| Snapchat Spotlight | Lecteur Spotlight | `snapchat.com/spotlight` | Incertaine |
| Facebook Reels | Onglet Reels seulement | `facebook.com/reel(s)` | Partielle |
| Likee, Kwai, Triller | Toute l'app | Sites correspondants | Incertaine |

La fiabilité est une estimation : la détection n'a été testée que sur des apps factices reprenant les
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

1. un écran rouge la recouvre aussitôt ;
2. le service fait « retour », ce qui ramène à l'écran précédent de l'app ;
3. si la vidéo est toujours là après deux essais, ou si l'app ne contient que ça, il revient à
   l'écran d'accueil du téléphone.

**Vie privée.** L'app n'a pas la permission Internet. Android ne lui transmet que les événements des
apps cochées et des navigateurs, où seule la barre d'adresse est lue. Seuls les réglages et le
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
[`Catalog.kt`](core/src/main/kotlin/com/miizix/bullshitblocker/core/Catalog.kt). Pour trouver le
nouvel identifiant, ouvrir une vidéo courte avec le service désactivé, puis :

```bash
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml
```

Chercher dans `ui.xml` un `resource-id` qui couvre tout l'écran et n'existe que dans le lecteur.
