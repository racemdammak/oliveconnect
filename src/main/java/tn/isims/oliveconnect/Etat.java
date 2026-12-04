package tn.isims.oliveconnect;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class Etat {
    private static final Set<String> LISTES = Set.of("parcelle", "etape", "affectation", "apport");
    private static final Map<String, String> RUBRIQUES = Map.ofEntries(
            Map.entry("vergers", "referentiels/vergers/verger"),
            Map.entry("varietes", "referentiels/varietes/variete"),
            Map.entry("ressources", "referentiels/ressources/*"),
            Map.entry("comptes", "comptes/compte"),
            Map.entry("pressoirs", "referentiels/pressoirs/pressoir"),
            Map.entry("recoltes", "recoltes/recolte"),
            Map.entry("tournees", "tournees/tournee"),
            Map.entry("alertes", "alertes/alerte"),
            Map.entry("livraisons", "livraisons/livraison"),
            Map.entry("receptions", "receptions/*"),
            Map.entry("incidents", "incidents/incident"),
            Map.entry("calendrier", "calendrierRessources/journee"),
            Map.entry("imports", "journalImports/import"),
            Map.entry("maturite", "donneesDynamiques/mesuresMaturite/mesureMaturite"),
            Map.entry("meteo", "donneesDynamiques/mesuresMeteo/mesureMeteo"),
            Map.entry("capacites", "donneesDynamiques/capacitesPressoir/capacitePressoir"),
            Map.entry("lots", "lots/lot"),
            Map.entry("triturations", "triturations/trituration")
    );

    private Etat() {}

    static Map<String, Object> lire(Document document) {
        Map<String, Object> etat = new LinkedHashMap<>();
        etat.put("aujourdhui", Metier.today().toString());
        RUBRIQUES.forEach((cle, chemin) -> etat.put(cle,
                Xml.select(document, "/oliveConnect/" + chemin).stream().map(Etat::projection).toList()));
        return etat;
    }

    private static Object projection(Element element) {
        var attributs = element.getAttributes();
        Map<String, Object> valeur = new LinkedHashMap<>();
        Map<String, List<Object>> listes = new LinkedHashMap<>();
        valeur.put("tag", element.getTagName());
        for (int i = 0; i < attributs.getLength(); i++) {
            var attribut = attributs.item(i);
            valeur.put(attribut.getNodeName(), attribut.getNodeValue());
        }
        for (var noeud = element.getFirstChild(); noeud != null; noeud = noeud.getNextSibling()) {
            if (noeud instanceof Element enfant) {
                String nom = enfant.getTagName();
                if (LISTES.contains(nom)) {
                    listes.computeIfAbsent(nom, cle -> new ArrayList<>()).add(projection(enfant));
                } else {
                    valeur.put(nom, projection(enfant));
                }
            }
        }
        if (valeur.size() == 1 && listes.isEmpty()) {
            return element.getTextContent();
        }
        valeur.putAll(listes);
        return valeur;
    }
}
