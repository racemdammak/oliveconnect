# OliveConnect — Application Java

## Démarrage

Ouvrir PowerShell dans le dossier `application` (celui qui contient `pom.xml`), avec un JDK 17 ou supérieur. Le dossier peut être copié dans un autre répertoire.

```powershell
.\mvnw.cmd package
java -jar target/oliveconnect.jar --demo
```

Ouvrir [OliveConnect](http://127.0.0.1:5000). La première compilation télécharge Maven et les dépendances. Les lancements suivants du JAR utilisent Java et les bibliothèques déjà incluses.

Le terminal affiche les identifiants et les mots de passe temporaires du mode démo à chaque lancement. Utiliser `admin` pour le tableau de bord de la coopérative, `AG-01` ou `AG-02` pour les récoltes, `CE-01` ou `CE-02` pour les tournées, et `TR-01` pour les livraisons. Les sessions et mots de passe temporaires expirent au redémarrage.

Sans `--demo`, l’application ouvre la base BaseX `OliveConnectWeb` dans `.local/data`. Elle crée la base à partir de `bd-xml/oliveconnect.xml` si elle est absente. Pour reprendre une installation existante, arrêter l’ancien serveur et utiliser le même répertoire de données. `OLIVECONNECT_DATA` permet d’indiquer un autre répertoire. `OLIVECONNECT_PORT` permet de changer le port.

Hors démo, définir le mot de passe de chaque identifiant existant dans un terminal interactif, serveur arrêté. Les empreintes sont enregistrées dans le dossier `acces` du répertoire de données choisi.

```powershell
java -jar target/oliveconnect.jar --configurer-acces admin
java -jar target/oliveconnect.jar --configurer-acces AG-01
java -jar target/oliveconnect.jar
```

L’agriculteur déclare, modifie ou annule ses demandes selon leur état. Le chef d’équipe suit ses tournées et met à jour leurs étapes. Le transporteur met à jour ses livraisons et signale leurs incidents. La planification, les autres opérations de gestion et les interfaces techniques requièrent le compte administrateur.

## Partage du dossier

Inclure `.mvn`, `bd-xml`, `src`, `static`, `pom.xml`, `mvnw` et `mvnw.cmd` dans la copie. Les dossiers `target`, `.local` et `.local-demo` sont recréés à la compilation ou au lancement. Les exclure pour partager la version de départ de la démo.

## Campagne de démonstration

La commande `java -jar target/oliveconnect.jar --demo` charge la campagne enrichie. Sa base se trouve dans `.local-demo/campagne-enrichie/data` et conserve les saisies au redémarrage. Les anciennes saisies de démonstration restent dans `.local-demo/data`.

Se connecter en tant qu’`admin` pour ce scénario. Les noms des personnes, des exploitations et de l’huilerie sont fictifs. Les lieux situent le scénario dans la région de Sfax.

| Rubrique | Cas à essayer |
| --- | --- |
| Comptes et accès | `AD-01` est un second administrateur. `AG-04` est désactivé et son historique reste visible. Pour tester sa connexion, réactiver son accès et lui définir un mot de passe. `AG-05` et `TR-04` sont actifs et sans dossier affecté. |
| Récoltes et alertes | `REC-03` est urgente, `REC-05` est refusée et `REC-06` est annulée. Les alertes `ALT-02` à `ALT-04` sont respectivement nouvelle, en cours et rejetée. |
| Tournées et logistique | Se connecter en tant que `CE-03` pour suivre une tournée à 60 % et une tournée planifiée. Avec `TR-03`, ouvrir `LIV-03` pour retrouver une livraison retardée et son incident. |
| Pressoir et traçabilité | À l’Huilerie des Terrasses, `REP-04` a un écart accepté de +10 kg, `REP-05` a un écart refusé de −75 kg et `REP-06` attend sa pesée. |

1. Ouvrir **Lots et traçabilité**. La réception `REP-01` est pesée à 485 kg pour 500 kg annoncés. La réception `REP-03` est conforme avec 280 kg.
2. Cliquer sur **Traiter l’écart** pour `REP-01`. Accepter le poids pesé et saisir, par exemple, « Tare vérifiée et poids confirmé au second passage ». Une réception avec un écart en attente ou refusé est bloquée pour la trituration.
3. Cliquer sur **Enregistrer une trituration**. Saisir 485 kg pour `LOT-01`, 280 kg pour `LOT-02` et 140 kg d’huile. Le tableau affiche les origines et les quantités utilisées. La fiche technique reste accessible à l’adresse `/api/tracabilite?id=<identifiant-du-lot-d-huile>`.
4. Pour essayer la gestion hors planning, identifier `REP-02` avec le bon de collecte de l’exploitation Ben Salem. Rattacher les 280 kg qui restent à affecter dans `LOT-01` et justifier l’origine, puis enregistrer la pesée dans **Pressoir**.
5. Pour vérifier les échanges techniques, importer les deux exemples de `bd-xml` via le dossier des flux automatiques décrit ci-dessous. Le rapport technique `/api/rapport?du=2026-11-21&au=2026-11-21` donne 325 kg/ha pour l’Olivette Ben Salem et 175 kg/ha pour l’Olivette Trabelsi.

L’application suit un lot d’olives par chargement. Un même lot peut être réparti entre plusieurs chargements, et plusieurs réceptions peuvent contribuer à un lot d’huile. Une réception peut alimenter plusieurs triturations dans la limite de son poids disponible.

## JAXB, XPath et validation XSD

Maven exécute XJC à partir de `bd-xml/oliveconnect.xsd`. Les classes annotées et `ObjectFactory` sont générées dans `target/generated-sources/jaxb`. JAXB convertit les documents et les objets avec `Unmarshaller` et `Marshaller`. Le même XSD valide les données à la lecture et à l’écriture. Le parseur DOM rejette les déclarations DTD.

- **Alerte terrain.** Déclarer une alerte, puis la traiter. XPath retrouve l’élément par son identifiant et JAXB le relit comme `AlerteType`. Le nouvel état est sérialisé vers BaseX. L’export technique `/api/alerte?id=<identifiant>` produit un fichier autonome, relisible avec le même XSD.
- **Pesée.** Dans **Pressoir**, saisir 900 kg de poids brut et 180 kg de tare. Java calcule 720 kg avec `BigDecimal`. Pour l’export, XPath retrouve la pesée dans la réception et JAXB la convertit en `PeseeType`, puis en document autonome. Une tare supérieure ou égale au poids brut est refusée.

Pour la fiche de traçabilité, XPath remonte de la trituration aux lots, parcelles, agriculteurs et variétés. JAXB sérialise la fiche avec le même XSD. XPath alimente aussi l’état de l’interface et sélectionne les étapes terminées du rapport. Le calcul du rendement et la fusion des flux sont réalisés en Java. BaseX assure la persistance du document XML.

## Flux externes automatiques

Avec l’application lancée, copier les fichiers depuis le dossier qui contient `pom.xml`.

```powershell
Copy-Item bd-xml/referentiels.xml, bd-xml/donnees-dynamiques.xml .local/flux/
```

Pour la démo, utiliser `.local-demo/campagne-enrichie/flux`. Avec `OLIVECONNECT_DATA`, utiliser le sous-dossier `flux` du répertoire choisi. L’application lit les deux fichiers au démarrage, puis toutes les minutes. Un flux automatique inchangé ne crée pas de nouvelle entrée dans le journal, même après redémarrage. Un import invalide laisse la base intacte et un diagnostic est consigné côté serveur. L’import à la demande passe par `POST /api/import` avec un fichier XML en corps de requête.

## Vérification

Depuis `application`, lancer `.\mvnw.cmd test`. Les tests utilisent des bases BaseX temporaires et vérifient les allers-retours de l’alerte et de la pesée, les imports, le journal, le rapport de rendement, le traitement des écarts et la relecture d’une fiche de traçabilité.

Les notifications SMS/e-mail et l’intégration IA restent à développer. Une livraison correspond à une benne.

Photo de l’oliveraie près de Sfax, Fle7a, domaine public. [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Sfax_oliviers.jpg)
