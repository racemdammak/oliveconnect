package tn.isims.oliveconnect;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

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

    static Map<String, Object> lire(Document document, Acces.Compte compte) {
        Map<String, Object> etat = new LinkedHashMap<>();
        etat.put("aujourdhui", Metier.today().toString());
        etat.put("comptes", List.of(compte));
        switch (compte.profil()) {
            case "agriculteur" -> {
                var vergers = lies(document, "vergers", "agriculteurRef", Set.of(compte.id()));
                etat.put("vergers", projeter(vergers));
                etat.put("recoltes", projeter(lies(document, "recoltes", "vergerRef", ids(vergers, "id"))));
                etat.put("alertes", projeter(lies(document, "alertes", "vergerRef", ids(vergers, "id"))));
            }
            case "chef_equipe" -> {
                var tournees = lies(document, "tournees", "chefEquipeRef", Set.of(compte.id()));
                var recoltesIds = tournees.stream().flatMap(t -> Xml.select(t, "etape").stream())
                        .map(e -> e.getAttribute("recolteRef")).collect(Collectors.toSet());
                var recoltes = lies(document, "recoltes", "id", recoltesIds);
                var ressourcesIds = tournees.stream().flatMap(t -> Xml.select(t, "affectation").stream())
                        .map(e -> e.getAttribute("ressourceRef")).collect(Collectors.toSet());
                etat.put("tournees", projeter(tournees));
                etat.put("recoltes", projeter(recoltes));
                etat.put("vergers", lies(document, "vergers", "id", ids(recoltes, "vergerRef")).stream()
                        .map(e -> Map.of("id", e.getAttribute("id"), "nom", e.getElementsByTagName("nom").item(0).getTextContent()))
                        .toList());
                etat.put("ressources", projeter(lies(document, "ressources", "id", ressourcesIds)));
            }
            case "transporteur" -> {
                var livraisons = lies(document, "livraisons", "transporteurRef", Set.of(compte.id()));
                etat.put("livraisons", projeter(livraisons));
                etat.put("incidents", projeter(lies(document, "incidents", "livraisonRef", ids(livraisons, "id"))));
                etat.put("ressources", projeter(lies(document, "ressources", "id", ids(livraisons, "benneRef"))));
                etat.put("pressoirs", projeter(lies(document, "pressoirs", "id", ids(livraisons, "pressoirRef"))));
            }
            default -> throw new Droits.Refus();
        }
        return etat;
    }

    private static List<Element> lies(Document document, String rubrique, String attribut, Set<String> valeurs) {
        return Xml.select(document, "/oliveConnect/" + RUBRIQUES.get(rubrique)).stream()
                .filter(e -> valeurs.contains(e.getAttribute(attribut))).toList();
    }

    private static Set<String> ids(List<Element> elements, String attribut) {
        return elements.stream().map(e -> e.getAttribute(attribut)).collect(Collectors.toSet());
    }

    private static List<Object> projeter(List<Element> elements) {
        return elements.stream().map(Etat::projection).toList();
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
