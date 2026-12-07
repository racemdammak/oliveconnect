package tn.isims.oliveconnect;

import org.w3c.dom.Document;

import java.util.Set;

final class Droits {
    static final Set<String> PROFILS = Set.of("agriculteur", "chef_equipe", "transporteur", "administrateur");

    static final class Refus extends RuntimeException {
        Refus() {
            super("Vous n’avez pas les droits pour cette action.");
        }
    }

    private Droits() {}

    static void verifier(Acces.Compte compte, Document document, String action, Formulaire form) {
        if (compte.admin()) return;
        String id = compte.id();
        boolean permis = switch (compte.profil()) {
            case "agriculteur" -> switch (action) {
                case "recolte" -> appartient(document, "referentiels/vergers/verger", form.text("verger"), "agriculteurRef", id);
                case "recolte-modifier" -> Set.of("modifier", "annuler").contains(form.text("operation"))
                        && Xml.select(document, "/oliveConnect/recoltes/recolte").stream()
                        .filter(r -> r.getAttribute("id").equals(form.text("id")))
                        .anyMatch(r -> appartient(document, "referentiels/vergers/verger",
                                r.getAttribute("vergerRef"), "agriculteurRef", id));
                default -> false;
            };
            case "chef_equipe" -> action.equals("tournee-suivre") && form.optional("operation").isEmpty()
                    && appartient(document, "tournees/tournee", form.text("id"), "chefEquipeRef", id);
            case "transporteur" -> switch (action) {
                case "livraison-suivre" -> appartient(document, "livraisons/livraison", form.text("id"), "transporteurRef", id);
                case "incident" -> appartient(document, "livraisons/livraison", form.text("livraison"), "transporteurRef", id);
                default -> false;
            };
            default -> false;
        };
        if (!permis) throw new Refus();
    }

    private static boolean appartient(Document document, String chemin, String id, String attribut, String proprietaire) {
        return Xml.select(document, "/oliveConnect/" + chemin).stream().anyMatch(e ->
                e.getAttribute("id").equals(id) && e.getAttribute(attribut).equals(proprietaire));
    }
}
