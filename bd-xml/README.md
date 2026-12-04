# OliveConnect — Base XML

| Fichier | Contenu |
| --- | --- |
| `oliveconnect.xml` | Campagne fictive à Agareb et Menzel Chaker, avec deux lots pesés et une réception hors planning. |
| `oliveconnect.xsd` | Schéma XSD 1.0 de la base, des deux formats d’import, de l’alerte, de la pesée, du rapport de rendement et de la fiche de traçabilité. |
| `referentiels.xml` | Flux partiel qui ajoute une benne de réserve. Le même format accepte les variétés, les vergers et parcelles, les ressources et les pressoirs. |
| `donnees-dynamiques.xml` | Flux qui fournit une mesure météo, une mesure de maturité et une capacité journalière de pressoir. |

## Persistance et échanges

Le serveur Java valide le document initial avant de créer la base BaseX `OliveConnectWeb`. Si la base existe, il l’ouvre et valide son document. Les objets JAXB sont générés à la compilation à partir de ce même XSD.

Les imports valident le fichier reçu puis la base après fusion. Un enregistrement de même type et de même identifiant est remplacé. Si une référence est introuvable après fusion, l’import échoue avant l’écriture dans BaseX. Le journal indique le type de flux, le fichier, l’horodatage et le nombre d’enregistrements reçus. Les imports automatiques retiennent aussi une empreinte pour ignorer un fichier inchangé.

Le rapport retient les étapes terminées selon la date de leur tournée, bornes incluses. Il divise le poids récolté par la superficie totale des parcelles du verger. Sur les données d’exemple, 780 kg sur 2,4 ha donnent 325 kg/ha. L’interface permet de télécharger un rapport, une alerte, une pesée ou la base entière. [Guide de l’application](../README.md)

## Correspondance UML, XSD et Java

| Concept métier | Représentation XML et Java |
| --- | --- |
| Verger et parcelles | `VergerType` contient des `ParcelleType`. Chaque parcelle référence une variété et chaque verger référence un agriculteur. |
| Récolte et alerte | `RecolteType` et `AlerteType` référencent un verger. L’alerte contient une position décimale et une décision facultative. |
| Tournée et affectations | `TourneeType` contient au moins une `EtapeType` liée à une récolte et des affectations de ressources facultatives. |
| Ressources | Ouvrier, tracteur, benne et matériel étendent `RessourceType` via `xs:extension` et l’héritage dans les classes JAXB. |
| Livraison et réception | `LivraisonType` relie tournée, benne et pressoir. Une réception hors planning référence directement la benne et le pressoir et exige un motif. |
| Pesée | Une réception contient zéro ou une `PeseeType`. Les poids sont des `xs:decimal` représentés par `BigDecimal` en Java. |
| Lot et chargement | `LotOlivesType` fixe la parcelle, la récolte, la tournée, l’agriculteur et la variété à l’origine du lot. Un `ChargementLotType` associe une portion annoncée à une livraison ou à une réception hors planning. |
| Contrôle des écarts | Le poids pesé net moins le poids annoncé donne l’écart signé. Une décision explicite enregistre le motif et l’horodatage. |
| Trituration | `TriturationType` associe chaque portion utilisée à sa réception. La fiche XML expose les origines et les quantités utilisées. |

Les entités ont un attribut `id` de type `xs:ID`. Le XSD utilise `xs:key` et `xs:keyref` pour contrôler les associations dans la base complète. Les fichiers d’échange contrôlent d’abord le format des références et leur existence est vérifiée après fusion. Les poids sont exprimés en kilogrammes et les superficies en hectares.

Les références XSD contrôlent l’existence des parcelles, lots et réceptions. Les règles Java vérifient que la parcelle appartient au verger, que la tournée a terminé l’étape de récolte, que le poids affecté reste dans la limite du poids récolté et que le poids utilisé reste dans la limite du poids accepté. L’écart est recalculé à partir des poids enregistrés. La décision et sa justification sont conservées dans le XML.

Les lieux de la campagne sont réels et les exploitations fictives. [Carte du gouvernorat de Sfax](https://cgdr.nat.tn/upload/files/gouvchiffres/gech2017/Sfax%20en%20chiffres%202017.pdf#page=99)
