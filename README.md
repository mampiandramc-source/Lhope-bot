# Lhope Bot

Lhope Bot est une application Android native (Kotlin) avec un navigateur Web dans une fenêtre flottante libre, déplaçable et redimensionnable.

## Première version
- Activité de lancement simple.
- Autorisation Android « Afficher par-dessus les autres applications ».
- Fenêtre flottante au-dessus des autres applications.
- Déplacement par la barre de titre.
- Redimensionnement depuis la poignée en bas à droite.
- WebView avec navigation, retour, avance et actualisation.
- Recherche des liens Instagram présents dans les liens de la page et sélection pour les ouvrir.

## Configuration technique
- Android natif / Kotlin
- Min SDK : 26 (Android 8.0)
- Compile SDK : 35
- Application ID : `com.lhope.bot`

## Compilation
Ouvrir le dépôt dans Android Studio, synchroniser Gradle, puis lancer la configuration `app`.
Le projet nécessite JDK 17 et Android SDK 35. Le dépôt ne contient pas encore le Gradle Wrapper.

## Notes
La fenêtre flottante nécessite l'autorisation spéciale Android. Certains sites, notamment Instagram, peuvent limiter l'accès ou l'affichage de leurs pages dans WebView.
