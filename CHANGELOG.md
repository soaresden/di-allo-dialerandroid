# 📜 Nouveautés de Di-Allô

Les versions sont numérotées `AAAA-MM-JJ-NN` (date du build, puis numéro du build du jour).
La dernière version est dans les [Releases](../../releases). Seules les versions récentes sont listées ici.

## 2026-12-16-01
- 🐞 *(Di-Allô F)* **Correctif restauration des SMS** : sur certains téléphones Xiaomi (HyperOS), après avoir choisi Di-Allô comme app SMS, l'import ne démarrait jamais et aucune progression ne s'affichait. Di-Allô croyait que le rôle lui avait été refusé. Il vérifie maintenant le rôle directement auprès d'Android : l'import se lance, et l'encadré « Remettre Google Messages par défaut » s'affiche bien ensuite

## 2026-12-15-01
- 🐞 **Correctif double appel** : quand le 2e appel partait en messagerie, Android oubliait parfois de prévenir Di-Allô. L'écran restait sur « Double appel… », et « Raccrocher et répondre » coupait l'appel en cours pour un appel qui n'existait plus. Di-Allô vérifie maintenant auprès d'Android qu'un appel qui sonne existe encore, et retire tout seul un appel fantôme au bout de quelques secondes

## 2026-12-14-01
- 🐞 **Correctif** : quand le téléphone manque de mémoire, Android peut fermer Di-Allô en plein appel et confier l'appel au dialer du système. La notification de Di-Allô restait alors affichée avec son chrono, et « Raccrocher » ne faisait rien. Maintenant « Raccrocher » coupe bien l'appel, toucher la notification ouvre l'écran d'appel du système, et elle disparaît à la fin de l'appel
- 🧹 Version Play Store : bibliothèques inutilisées retirées (alertes « 16 ko » et « fragment » de la Play Console)

## 2026-12-10-02
- 🐞 **Correctif** : l'écran d'appel pouvait se fermer brutalement quand on lâchait le curseur « glisser pour raccrocher » avant le bout

## 2026-12-10-01
- ⚡ Appli plus légère : le code inutilisé est retiré à la compilation, le code de Di-Allô passe d'environ 50 Mo à moins de 10 Mo. Rien ne change à l'usage

## 2026-12-06-01
- ⌚ Montre : la liste des contacts du clavier reste dans la partie large de l'écran rond, plus rien n'est rogné par le bord

## 2026-12-05-03
- ⌚ Montre : nouveau clavier. Les touches sont à gauche, les contacts trouvés (nom et numéro) à droite, il suffit d'en toucher un pour appeler. Clavier vide : favoris et contacts les plus appelés. Appui long sur ⌫ pour tout effacer, sur 0 pour « + »
- ⌚ *(Di-Allô F)* Réglages › Montre : l'adresse IP, les ports et le code se tapent au clavier numérique. L'adresse est préremplie avec le début de celle du Wi-Fi

## 2026-12-05-02
- ⌚ *(Di-Allô F)* **Installer et mettre à jour l'appli montre depuis le téléphone**, sans ordinateur : Réglages › Raccourcis › Montre. On associe la montre une fois (débogage sans fil, adresse et code), puis un bouton installe ou met à jour. Di-Allô indique si la montre est à jour
- ⌚ Montre : la version s'écrit avec « -w » (2026-12-05-02f-w)

## 2026-12-05-01
- ⌚ **Appli montre Wear OS** : clavier T9 avec le meilleur contact en direct, récents, « Rappeler » le dernier appel, complication des appels manqués. C'est le téléphone qui appelle

## 2026-11-30-01
- 🔗 Numéro surligné dans Chrome (ou lien « tel: » d'une autre appli) › Appeler avec Di-Allô : le numéro arrive dans le clavier, prêt à appeler

## 2026-11-29-01
- 👤 Récents : le nom affiché est celui du contact **actuel**, comme dans le Téléphone de Google. Avant, Di-Allô reprenait le nom gardé dans le journal au moment de l'appel, qui pouvait être faux (contact renommé ou supprimé, numéro qui a changé de propriétaire, mauvais rapprochement du système)
- 📱 Écran d'appel : la ligne « Allumer l'écran » disparaît. Sur Xiaomi, son réglage ouvrait une page vide, et l'écran s'allume déjà avec les autres autorisations

## 2026-11-27-03
- 🔔 **Correctif important** : après un appel raccroché par le correspondant, l'appel suivant pouvait ne pas sonner. La tonalité de fin d'appel ne touche plus au mode audio du téléphone
- 📴 Fin d'appel : un seul « tut » au lieu de trois

## 2026-11-27-02
- 📱 **Écran d'appel** : Di-Allô vérifie les autorisations qui allument l'écran pour un appel (notifications plein écran, « Allumer l'écran », et sur Xiaomi « Afficher sur l'écran de verrouillage » et « Fenêtres pop-up en arrière-plan »). Il prévient s'il en manque une et ouvre le bon réglage. Aussi dans Réglages › Téléphone
- 📴 Tonalité de fin d'appel « tut tut tut » quand le correspondant raccroche ou que l'appel coupe

## 2026-11-27-01
- 📱 Appel entrant : l'écran s'allume tout seul, même verrouillé. Sur HyperOS / MIUI il fallait parfois appuyer sur le bouton pour voir qui appelait

## 2026-11-26-09
- ⌨️ **Clavier réductible** : flèche ⌄ à gauche du numéro, ou fais défiler la liste vers le bas, et la liste prend tout l'écran. Le bouton « Clavier » le rouvre (avec « Appeler » si un numéro est tapé)
- ⭐ Étoile sur chaque contact de la liste du clavier : elle montre s'il est en favori, et un appui l'ajoute ou le retire
- 🎵 Mode composeur en violet : touches teintées, 💾 violet. Plus rien ne ressemble au bouton d'appel vert
- ♻️ Après « Restaurer », les favoris et le widget Favoris sont à jour tout de suite

## 2026-11-26-08
- 🎨 Restauration : le thème et les polices choisies reviennent tout de suite. L'écran gardait l'ancien thème après « Restaurer »
- 💾 Les sauvegardes sont gardées un mois (au lieu des 7 dernières), dans les deux versions

## 2026-11-26-07
- 🏷️ Fichiers renommés : `Di-Allo-github-<version>.apk` (Di-Allô F) et `Di-Allo-playstore-<version>.aab`. Le système de mise à jour de Di-Allô F reconnaît le fichier « github »

## 2026-11-26-06
- 🔀 **Deux versions installables côte à côte** : Di-Allô (Play Store) et **Di-Allô F** (GitHub, version complète : enregistrement des appels, messagerie visuelle, sauvegarde des SMS). Di-Allô F a son propre identifiant, son nom et son icône : lunettes miroir et éclats sur fond violet
- 📦 Anciennes installations GitHub : cette dernière mise à jour explique comment passer à la version du Play Store (sauvegarder, désinstaller, installer depuis le Store, restaurer)
- ♻️ Restauration : les réglages (thème, instrument, langue, haut-parleur auto…) sont bien remis. Juste après le choix du dossier, la sauvegarde automatique les écrasait avant qu'on ait pu toucher « Restaurer »
- 💾 Les réglages sauvegardés comprennent aussi la numérotation rapide, les numéros favoris, le choix de SIM par numéro et les réglages d'enregistrement
- 📁 Dans un même dossier de travail, chaque version garde ses fichiers et peut restaurer ceux de l'autre

## 2026-11-26-04
- 🎼 Éditeur de mélodie : on choisit l'instrument de la mélodie en touchant son nom en haut. Soit **🎚️ Son des touches** (la mélodie suit l'instrument choisi dans Réglages), soit un instrument précis, gardé avec la mélodie
