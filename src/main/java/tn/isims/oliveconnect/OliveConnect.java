package tn.isims.oliveconnect;

import org.w3c.dom.Document;
import tn.isims.oliveconnect.xml.AlerteType;
import tn.isims.oliveconnect.xml.CompteType;
import tn.isims.oliveconnect.xml.OliveConnectType;
import tn.isims.oliveconnect.xml.PeseeType;
import tn.isims.oliveconnect.xml.ProfilType;
import tn.isims.oliveconnect.xml.ReceptionHorsPlanningType;
import tn.isims.oliveconnect.xml.ReceptionType;
import tn.isims.oliveconnect.xml.RecolteType;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class OliveConnect implements AutoCloseable {
    static final int MAX_XML_BYTES = 2_000_000;
    static final Set<String> ACTIONS = Set.of(
            "verger", "recolte", "recolte-modifier", "alerte", "alerte-traiter", "tournee", "tournee-suivre",
            "calendrier", "livraison", "livraison-suivre", "incident", "reception", "pesee",
            "lot", "chargement-lot", "controle-ecart", "trituration");
    private static final String ALERTES = "/oliveConnect/alertes/alerte";
    private static final String RECEPTIONS = "/oliveConnect/receptions/*";
    private static final Acces.Compte ADMIN = new Acces.Compte(Acces.ADMIN, "Administration", "administrateur");

    private final Xml xml;
    private final BaseXml base;

    OliveConnect(Path home) throws Exception {
        xml = new Xml();
        byte[] initial = Xml.resource("/xml/oliveconnect.xml");
        readBase(xml.document(initial));
        base = new BaseXml(home, initial);
        try {
            readBase(xml.document(base.read()));
        } catch (IOException | RuntimeException error) {
            close();
            throw error;
        }
    }

    synchronized void modifier(String action, Formulaire form) throws IOException {
        modifier(ADMIN, action, form);
    }

    synchronized void modifier(Acces.Compte compte, String action, Formulaire form) throws IOException {
        Document document = xml.document(base.read());
        Droits.verifier(compte, document, action, form);
        var data = readBase(document);
        switch (action) {
            case "verger" -> Metier.nouveauVerger(data, form);
            case "recolte" -> Metier.recolte(data, form);
            case "recolte-modifier" -> Metier.modifierRecolte(data, form);
            case "alerte" -> Metier.alerte(data, form);
            case "alerte-traiter" -> {
                String id = form.text("id");
                var alerte = lireAlerte(document, id);
                Metier.traiterAlerte(alerte, form);
                String recolteId = form.optional("recolte");
                if (!recolteId.isEmpty()) {
                    var recolte = Metier.find(data.getRecoltes().getRecolte(),
                            RecolteType::getId, recolteId);
                    if (!alerte.getVergerRef().equals(recolte.getVergerRef())) {
                        throw new IllegalArgumentException("La récolte doit concerner le verger de l’alerte.");
                    }
                    alerte.setRecolteRef(recolteId);
                } else if (form.data().has("recolte")) {
                    alerte.setRecolteRef(null);
                }
                data.getAlertes().getAlerte().replaceAll(a -> id.equals(a.getId()) ? alerte : a);
            }
            case "tournee" -> Metier.tournee(data, form);
            case "tournee-suivre" -> Metier.suivreTournee(data, form);
            case "calendrier" -> Metier.calendrier(data, form);
            case "livraison" -> Metier.livraison(data, form);
            case "livraison-suivre" -> Metier.suivreLivraison(data, form);
            case "incident" -> Metier.incident(data, form);
            case "reception" -> Metier.reception(data, form);
            case "pesee" -> peser(document, data, form);
            case "lot" -> Tracabilite.creerLot(data, form);
            case "chargement-lot" -> Tracabilite.rattacher(data, form);
            case "controle-ecart" -> Tracabilite.decider(data, form);
            case "trituration" -> Tracabilite.triturer(data, form);
            default -> throw new IllegalArgumentException("Action introuvable.");
        }
        save(data);
    }

    // sérialisation XML
    private void peser(Document document, OliveConnectType data, Formulaire form) {
        String id = form.text("id");
        var element = Xml.byId(document, RECEPTIONS, id);
        var receptions = data.getReceptions();
        if (element.getTagName().equals("reception")) {
            var reception = Metier.find(receptions.getReception(), ReceptionType::getId, id);
            reception.setPesee(Metier.pesee(reception.getPesee(), form));
        } else {
            var reception = Metier.find(receptions.getReceptionHorsPlanning(), ReceptionHorsPlanningType::getId, id);
            reception.setPesee(Metier.pesee(reception.getPesee(), form));
        }
    }

    synchronized Map<String, Object> etat() throws IOException {
        var document = xml.document(base.read());
        var etat = Etat.lire(document);
        Tracabilite.completerEtat(readBase(document), etat);
        return etat;
    }

    synchronized Map<String, Object> etat(Acces.Compte compte) throws IOException {
        if (compte.admin()) return etat();
        return Etat.lire(xml.document(base.read()), compte);
    }

    synchronized List<Acces.Compte> comptes() throws IOException {
        var document = xml.document(base.read());
        return Xml.select(document, "/oliveConnect/comptes/compte").stream()
                .filter(e -> !Set.of("true", "1").contains(e.getAttribute("desactive").strip())).map(e ->
                        new Acces.Compte(e.getAttribute("id"), e.getElementsByTagName("nom").item(0).getTextContent(),
                                e.getElementsByTagName("profil").item(0).getTextContent()))
                .filter(c -> !c.id().equalsIgnoreCase(Acces.ADMIN) && Droits.PROFILS.contains(c.profil())).toList();
    }

    Acces.Compte compte(String id) throws IOException {
        if (Acces.ADMIN.equals(id)) return ADMIN;
        return comptes().stream().filter(c -> c.id().equals(id)).findFirst().orElse(null);
    }

    synchronized void gererCompte(Acces.Compte administrateur, Formulaire form, Acces acces) throws IOException {
        var acteur = compte(administrateur.id());
        if (acteur == null || !acteur.admin()) throw new Droits.Refus();

        String id = form.text("id");
        if (!id.matches("[A-Za-z_][A-Za-z0-9_-]{0,63}")
                || id.matches("(?i)CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9]")) {
            throw new IllegalArgumentException("Identifiant invalide. Utilisez une lettre ou un tiret bas au début, puis des lettres, chiffres, tirets ou tirets bas (64 caractères maximum).");
        }
        if (Acces.ADMIN.equalsIgnoreCase(id)) {
            throw new IllegalArgumentException("Le compte administrateur intégré est protégé.");
        }

        var data = readBase(xml.document(base.read()));
        var comptes = data.getComptes().getCompte();
        switch (form.choice("operation", Set.of("creer", "modifier", "mot-de-passe"))) {
            case "creer" -> {
                if (comptes.stream().anyMatch(c -> c.getId().equalsIgnoreCase(id))) {
                    throw new IllegalArgumentException("Cet identifiant est déjà utilisé.");
                }
                var nouveau = new CompteType();
                nouveau.setId(id);
                nouveau.setNom(form.text("nom"));
                nouveau.setProfil(ProfilType.fromValue(form.choice("profil", Droits.PROFILS)));
                comptes.add(nouveau);
                byte[] contenu = xml.write(Xml.FACTORY.createOliveConnect(data));
                acces.definirMotDePasse(id, form);
                base.write(contenu);
            }
            case "modifier" -> {
                var cible = Metier.find(comptes, CompteType::getId, id);
                var profil = ProfilType.fromValue(form.choice("profil", Droits.PROFILS));
                boolean desactive = form.choice("statut", Set.of("actif", "desactive")).equals("desactive");
                if (id.equals(acteur.id()) && (desactive || profil != ProfilType.ADMINISTRATEUR)) {
                    throw new IllegalArgumentException("Vous ne pouvez pas retirer votre propre accès administrateur.");
                }
                boolean droitsModifies = cible.getProfil() != profil || cible.isDesactive() != desactive;
                cible.setNom(form.text("nom"));
                cible.setProfil(profil);
                cible.setDesactive(desactive ? Boolean.TRUE : null);
                save(data);
                if (droitsModifies) acces.revoquerSessions(id);
            }
            case "mot-de-passe" -> {
                Metier.find(comptes, CompteType::getId, id);
                acces.definirMotDePasse(id, form);
            }
        }
    }

    //sérialisation XML
    synchronized byte[] exporterObjet(String action, String id) throws IOException {
        var document = xml.document(base.read());
        if (action.equals("alerte")) {
            return xml.write(Xml.FACTORY.createAlerte(lireAlerte(document, id)));
        }
        var reception = Xml.byId(document, RECEPTIONS, id);
        var weights = Xml.select(reception, "pesee");
        if (weights.isEmpty()) {
            throw new IllegalArgumentException("Cette réception n’a pas encore été pesée.");
        }
        var pesee = xml.read(weights.get(0), "pesee", PeseeType.class);
        return xml.write(Xml.FACTORY.createPesee(pesee));
    }

    synchronized byte[] exporterTracabilite(String id) throws IOException {
        var document = xml.document(base.read());
        var fiche = Tracabilite.fiche(document, readBase(document), id);
        return xml.write(Xml.FACTORY.createFicheTracabilite(fiche));
    }

    synchronized byte[] exporterBase() throws IOException {
        return base.read();
    }

    synchronized byte[] exporterComptes() throws IOException {
        var comptes = readBase(xml.document(base.read())).getComptes();
        var admin = new CompteType();
        admin.setId(ADMIN.id());
        admin.setNom(ADMIN.nom());
        admin.setProfil(ProfilType.fromValue(ADMIN.profil()));
        comptes.getCompte().removeIf(compte -> ADMIN.id().equalsIgnoreCase(compte.getId()));
        comptes.getCompte().add(0, admin);
        return xml.write(Xml.FACTORY.createComptes(comptes));
    }

    synchronized byte[] rapport(LocalDate du, LocalDate au) throws IOException {
        var document = xml.document(base.read());
        var rapport = EchangesXml.rapport(document, readBase(document), du, au);
        return xml.write(Xml.FACTORY.createRapportRendements(rapport));
    }

    synchronized void importer(byte[] content, String filename, boolean automatique) throws IOException {
        if (content.length == 0 || content.length > MAX_XML_BYTES) {
            throw new IllegalArgumentException("Le fichier doit contenir au maximum 2 Mo.");
        }
        String nom = filename.replace('\\', '/');
        nom = nom.substring(nom.lastIndexOf('/') + 1).replaceAll("(?U)[^\\w. -]", "_");
        nom = nom.substring(0, Math.min(nom.length(), 100)).replaceAll("^[ .]+|[ .]+$", "");
        if (nom.isEmpty()) {
            nom = "import.xml";
        }
        var data = readBase(xml.document(base.read()));
        if (EchangesXml.importer(xml, data, content, nom, automatique)) {
            save(data);
        }
    }

    private AlerteType lireAlerte(Document document, String id) {
        return xml.read(Xml.byId(document, ALERTES, id), "alerte", AlerteType.class);
    }

    private OliveConnectType readBase(Document document) {
        return xml.read(document, "oliveConnect", OliveConnectType.class);
    }

    private void save(OliveConnectType data) throws IOException {
        Tracabilite.verifierParcelles(data);
        base.write(xml.write(Xml.FACTORY.createOliveConnect(data)));
    }

    @Override
    public synchronized void close() {
        base.close();
    }
}
