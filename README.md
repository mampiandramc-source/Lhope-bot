# Lhope Bot

Application Android native (Kotlin) pour automatiser des actions textuelles à l'écran dans les navigateurs, dont Chrome et Quetta.

## Première base fonctionnelle

- Éditeur de scénarios natif : ajouter, modifier, supprimer et réordonner les actions.
- Chaque action possède un texte principal, une cible de clic facultative et un saut vers une action.
- Conditions alternatives ordonnées : si le texte principal est absent, le bot vérifie les conditions et exécute l'action correspondante.
- Boucle : après la dernière action, le bot attend que le texte de déclenchement réapparaisse avant de repartir à l'action 1.
- Sécurité : si aucun texte principal ni aucune condition n'apparaît pendant le délai de recherche, le bot se met en pause sans effectuer de clic.
- Panneau flottant : pause, reprise, arrêt et fermeture.
- Scénario conservé localement sur le téléphone.

## Installation et premier lancement

1. Installer l'APK debug généré par GitHub Actions.
2. Ouvrir Lhope Bot.
3. Appuyer sur « Activer l'accès à l'écran ».
4. Dans les paramètres Android > Accessibilité, activer « Lhope Bot ».
5. Revenir dans l'application, créer les actions et démarrer.

## Limites de cette première version

La lecture s'appuie sur les textes exposés par l'arbre d'accessibilité Android. Les éléments purement graphiques ou les textes dessinés dans une image ne sont pas encore reconnus par OCR. L'ajout d'une capture d'écran et d'un moteur OCR sera une étape suivante. La compatibilité exacte des éléments cliquables dépend de la façon dont chaque navigateur expose sa page à Android Accessibility.

Le bot ne clique pas si aucune correspondance n'est trouvée : après 10 secondes de recherche, il se met en pause et affiche la raison.
