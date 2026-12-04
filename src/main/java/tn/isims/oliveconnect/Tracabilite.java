package tn.isims.oliveconnect;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import tn.isims.oliveconnect.xml.*;

import javax.xml.datatype.DatatypeConstants;
import javax.xml.datatype.XMLGregorianCalendar;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class Tracabilite {
    private static final String RACINE = "/oliveConnect/";

    private Tracabilite() {}

    static void creerLot(OliveConnectType base, Formulaire form) {
        var tournee = Metier.find(base.getTournees().getTournee(), TourneeType::getId, form.text("tournee"));
        var recolte = Metier.find(base.getRecoltes().getRecolte(), RecolteType::getId, form.text("recolte"));
        var verger = Metier.verger(base, recolte.getVergerRef());
        var parcelle = Metier.find(verger.getParcelle(), ParcelleType::getId, form.text("parcelle"));
        var etape = tournee.getEtape().stream()
                .filter(e -> e.getRecolteRef().equals(recolte.getId()) && e.getStatut() == StatutEtapeType.TERMINEE)
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Choisissez une étape de récolte terminée."));
        var poids = form.number("poids", true);
        var dejaAlloue = lots(base).stream()
                .filter(l -> l.getRecolteRef().equals(recolte.getId()) && l.getTourneeRef().equals(tournee.getId()))
                .map(LotOlivesType::getPoidsRecolteKg).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (dejaAlloue.add(poids).compareTo(etape.getQuantiteRecolteeKg()) > 0) {
            throw new IllegalArgumentException("Le total des lots dépasserait le poids récolté pour cette étape.");
        }
        var lot = new LotOlivesType();
        lot.setId(Metier.id("LOT"));
        lot.setParcelleRef(parcelle.getId());
        lot.setRecolteRef(recolte.getId());
        lot.setTourneeRef(tournee.getId());
        lot.setAgriculteurRef(verger.getAgriculteurRef());
        lot.setVarieteRef(parcelle.getVarieteRef());
        lot.setPoidsRecolteKg(poids);
        if (base.getLots() == null) {
            base.setLots(new LotsType());
        }
        base.getLots().getLot().add(lot);
    }

    static void rattacher(OliveConnectType base, Formulaire form) {
        String id = form.text("id");
        String nature = form.choice("nature", Set.of("livraison", "hors_planning"));
        var lot = Metier.find(lots(base), LotOlivesType::getId, form.text("lot"));
        var poids = form.number("poids", true);
        var chargement = new ChargementLotType();
        chargement.setLotRef(lot.getId());
        chargement.setPoidsAnnonceKg(poids);
        if (poids.compareTo(restantLot(base, lot)) > 0) {
            throw new IllegalArgumentException("Le poids annoncé dépasse le poids restant à affecter pour ce lot.");
        }
        if (nature.equals("livraison")) {
            var livraison = Metier.find(base.getLivraisons().getLivraison(), LivraisonType::getId, id);
            if (livraison.getChargementLot() != null) {
                throw new IllegalArgumentException("Cette livraison est déjà rattachée à un lot.");
            }
            if (!livraison.getTourneeRef().equals(lot.getTourneeRef())) {
                throw new IllegalArgumentException("Le lot doit provenir de la tournée de cette livraison.");
            }
            verifierCapacite(base, livraison.getBenneRef(), poids);
            livraison.setChargementLot(chargement);
        } else {
            var reception = Metier.find(base.getReceptions().getReceptionHorsPlanning(), ReceptionHorsPlanningType::getId, id);
            if (reception.getChargementLot() != null) {
                throw new IllegalArgumentException("L’origine de cette réception est déjà renseignée.");
            }
            var tournee = Metier.find(base.getTournees().getTournee(), TourneeType::getId, lot.getTourneeRef());
            if (jour(reception.getHeureArrivee()).isBefore(jour(tournee.getDate()))) {
                throw new IllegalArgumentException("Le lot doit avoir été récolté avant son arrivée.");
            }
            verifierCapacite(base, reception.getBenneRef(), poids);
            reception.setJustificationOrigine(form.text("justification"));
            reception.setChargementLot(chargement);
        }
    }

    static void decider(OliveConnectType base, Formulaire form) {
        var reception = Metier.find(arrivages(base), Arrivage::id, form.text("id"));
        if (reception.ecart() == null || reception.ecart().signum() == 0 || reception.controle() != null) {
            throw new IllegalArgumentException("Cette réception n’a aucun écart de poids à traiter.");
        }
        var decision = form.choice("decision", DecisionEcartType::fromValue,
                Set.of(DecisionEcartType.ACCEPTE, DecisionEcartType.REFUSE));
        if (decision == DecisionEcartType.ACCEPTE && reception.ecart().signum() > 0) {
            var lot = Metier.find(lots(base), LotOlivesType::getId, reception.chargement().getLotRef());
            if (reception.ecart().compareTo(restantLot(base, lot)) > 0) {
                throw new IllegalArgumentException("Le surplus dépasse le poids récolté encore attribuable à ce lot.");
            }
            verifierCapacite(base, reception.benne(), reception.pesee().getPoidsNetKg());
        }
        var controle = new ControleEcartType();
        controle.setDecision(decision);
        controle.setMotif(form.text("motif"));
        controle.setHorodatage(Metier.now());
        if (reception.planifiee() != null) {
            reception.planifiee().setControleEcart(controle);
        } else {
            reception.horsPlanning().setControleEcart(controle);
        }
    }

    static void triturer(OliveConnectType base, Formulaire form) {
        String pressoir = form.text("pressoir");
        Metier.pressoir(base, pressoir);
        var quantites = new Formulaire(form.data().get("apports"));
        if (quantites.data().isEmpty()) {
            throw new IllegalArgumentException("Renseignez le poids utilisé pour au moins une réception.");
        }
        var trituration = new TriturationType();
        trituration.setId(Metier.id("TRI"));
        trituration.setPressoirRef(pressoir);
        trituration.setHorodatage(Metier.now());
        var arrives = arrivages(base);
        BigDecimal total = BigDecimal.ZERO;
        var ids = quantites.data().fieldNames();
        while (ids.hasNext()) {
            String id = ids.next();
            var reception = Metier.find(arrives, Arrivage::id, id);
            if (!pressoir.equals(reception.pressoir()) || !reception.utilisable()) {
                throw new IllegalArgumentException("La réception doit provenir de ce pressoir avec une origine et un poids validés.");
            }
            var poids = quantites.number(id, true);
            if (poids.compareTo(restantReception(base, reception)) > 0) {
                throw new IllegalArgumentException("Le poids utilisé dépasse le poids disponible pour la réception " + id + ".");
            }
            if (trituration.getHorodatage().compare(reception.heure()) == DatatypeConstants.LESSER) {
                throw new IllegalArgumentException("La trituration doit suivre la réception.");
            }
            var apport = new ApportTriturationType();
            apport.setReceptionRef(id);
            apport.setPoidsKg(poids);
            trituration.getApport().add(apport);
            total = total.add(poids);
        }
        var huile = form.number("huile", true);
        if (huile.compareTo(total) > 0) {
            throw new IllegalArgumentException("Le poids d’huile ne peut pas dépasser le poids d’olives utilisé.");
        }
        trituration.setHuileKg(huile);
        if (base.getTriturations() == null) {
            base.setTriturations(new TriturationsType());
        }
        base.getTriturations().getTrituration().add(trituration);
    }

    static void verifierParcelles(OliveConnectType base) {
        for (var lot : lots(base)) {
            var recolte = Metier.find(base.getRecoltes().getRecolte(), RecolteType::getId, lot.getRecolteRef());
            verifierParcelle(base, recolte.getVergerRef(), lot.getParcelleRef());
        }
        var mesures = base.getDonneesDynamiques().getMesuresMaturite();
        if (mesures != null) {
            for (var mesure : mesures.getMesureMaturite()) {
                if (mesure.getParcelleRef() != null) {
                    verifierParcelle(base, mesure.getVergerRef(), mesure.getParcelleRef());
                }
            }
        }
    }

    private static void verifierParcelle(OliveConnectType base, String verger, String parcelle) {
        if (Metier.verger(base, verger).getParcelle().stream().noneMatch(p -> parcelle.equals(p.getId()))) {
            throw new IllegalArgumentException("La parcelle " + parcelle + " doit appartenir au verger " + verger + ".");
        }
    }

    static void completerEtat(OliveConnectType base, Map<String, Object> etat) {
        Map<String, BigDecimal> restants = new LinkedHashMap<>();
        for (var lot : lots(base)) {
            restants.put(lot.getId(), restantLot(base, lot));
        }
        etat.put("poidsLotDisponible", restants);
        etat.put("receptionsLots", arrivages(base).stream().map(reception -> {
            Map<String, Object> ligne = new LinkedHashMap<>();
            ligne.put("id", reception.id());
            ligne.put("pressoirRef", reception.pressoir());
            ligne.put("lotRef", reception.chargement() == null ? null : reception.chargement().getLotRef());
            ligne.put("poidsAnnonceKg", reception.chargement() == null ? null : reception.chargement().getPoidsAnnonceKg());
            ligne.put("poidsNetKg", reception.pesee() == null ? null : reception.pesee().getPoidsNetKg());
            ligne.put("ecartKg", reception.ecart());
            ligne.put("utilisable", reception.utilisable());
            ligne.put("poidsDisponibleKg", reception.utilisable() ? restantReception(base, reception) : BigDecimal.ZERO);
            return ligne;
        }).toList());
    }

    static FicheTracabiliteType fiche(Document document, OliveConnectType base, String id) {
        var noeud = Xml.byId(document, RACINE + "triturations/trituration", id);
        var trituration = Metier.find(triturations(base), TriturationType::getId, id);
        var pressoir = Xml.byId(document, RACINE + "referentiels/pressoirs/pressoir", trituration.getPressoirRef());
        var fiche = new FicheTracabiliteType();
        fiche.setTriturationRef(id);
        fiche.setPressoir(texte(pressoir, "nom"));
        fiche.setHorodatage(trituration.getHorodatage());
        fiche.setHuileKg(trituration.getHuileKg());
        BigDecimal total = BigDecimal.ZERO;
        var arrives = arrivages(base);
        for (Element apport : Xml.select(noeud, "apport")) {
            String reception = apport.getAttribute("receptionRef");
            var arrive = Metier.find(arrives, Arrivage::id, reception);
            var origine = origine(document, arrive);
            BigDecimal poids = new BigDecimal(texte(apport, "poidsKg").strip());
            origine.setPoidsUtiliseKg(poids);
            fiche.getOrigine().add(origine);
            total = total.add(poids);
        }
        fiche.setPoidsOlivesKg(total);
        return fiche;
    }

    private static OrigineTracabiliteType origine(Document document, Arrivage reception) {
        var lot = Xml.byId(document, RACINE + "lots/lot", reception.chargement().getLotRef());
        var parcelle = Xml.byId(document, RACINE + "referentiels/vergers/verger/parcelle", lot.getAttribute("parcelleRef"));
        var verger = (Element) parcelle.getParentNode();
        var agriculteur = Xml.byId(document, RACINE + "comptes/compte", lot.getAttribute("agriculteurRef"));
        var variete = Xml.byId(document, RACINE + "referentiels/varietes/variete", lot.getAttribute("varieteRef"));
        var tournee = Xml.byId(document, RACINE + "tournees/tournee", lot.getAttribute("tourneeRef"));
        var origine = new OrigineTracabiliteType();
        origine.setLotRef(lot.getAttribute("id"));
        origine.setRecolteRef(lot.getAttribute("recolteRef"));
        origine.setParcelleRef(parcelle.getAttribute("id"));
        origine.setReceptionRef(reception.id());
        origine.setAgriculteur(texte(agriculteur, "nom"));
        origine.setVerger(texte(verger, "nom"));
        origine.setParcelle(texte(parcelle, "nom"));
        origine.setVariete(texte(variete, "nom"));
        origine.setDateRecolte(Metier.calendar(texte(tournee, "date").strip()));
        origine.setHeureReception(reception.heure());
        origine.setPoidsAnnonceKg(reception.chargement().getPoidsAnnonceKg());
        origine.setPoidsNetKg(reception.pesee().getPoidsNetKg());
        origine.setEcartKg(reception.ecart());
        origine.setControleEcart(reception.controle());
        if (reception.planifiee() != null) {
            origine.setLivraisonRef(reception.planifiee().getLivraisonRef());
        } else {
            origine.setJustificationOrigine(reception.horsPlanning().getJustificationOrigine());
        }
        return origine;
    }

    private static LocalDate jour(XMLGregorianCalendar date) {
        return LocalDate.of(date.getYear(), date.getMonth(), date.getDay());
    }

    private static String texte(Element element, String champ) {
        return Xml.select(element, champ).get(0).getTextContent();
    }

    private static List<LotOlivesType> lots(OliveConnectType base) {
        return base.getLots() == null ? List.of() : base.getLots().getLot();
    }

    private static List<TriturationType> triturations(OliveConnectType base) {
        return base.getTriturations() == null ? List.of() : base.getTriturations().getTrituration();
    }

    private static BigDecimal restantLot(OliveConnectType base, LotOlivesType lot) {
        var poidsLivraisons = base.getLivraisons().getLivraison().stream().map(LivraisonType::getChargementLot)
                .filter(c -> c != null && lot.getId().equals(c.getLotRef()))
                .map(ChargementLotType::getPoidsAnnonceKg).reduce(BigDecimal.ZERO, BigDecimal::add);
        var poidsHorsPlanning = base.getReceptions().getReceptionHorsPlanning().stream()
                .map(ReceptionHorsPlanningType::getChargementLot)
                .filter(c -> c != null && lot.getId().equals(c.getLotRef()))
                .map(ChargementLotType::getPoidsAnnonceKg).reduce(BigDecimal.ZERO, BigDecimal::add);
        var surplusAcceptes = arrivages(base).stream().filter(r -> r.chargement() != null
                && lot.getId().equals(r.chargement().getLotRef()) && r.controle() != null
                && r.controle().getDecision() == DecisionEcartType.ACCEPTE)
                .map(r -> r.ecart().max(BigDecimal.ZERO)).reduce(BigDecimal.ZERO, BigDecimal::add);
        return lot.getPoidsRecolteKg().subtract(poidsLivraisons).subtract(poidsHorsPlanning).subtract(surplusAcceptes);
    }

    private static BigDecimal restantReception(OliveConnectType base, Arrivage arrive) {
        var consomme = triturations(base).stream().flatMap(t -> t.getApport().stream())
                .filter(apport -> apport.getReceptionRef().equals(arrive.id()))
                .map(ApportTriturationType::getPoidsKg).reduce(BigDecimal.ZERO, BigDecimal::add);
        return arrive.pesee().getPoidsNetKg().subtract(consomme);
    }

    private static void verifierCapacite(OliveConnectType base, String benne, BigDecimal poids) {
        if (poids.compareTo(Metier.benne(base, benne).getCapaciteKg()) > 0) {
            throw new IllegalArgumentException("Le poids dépasse la capacité de cette benne.");
        }
    }

    private static List<Arrivage> arrivages(OliveConnectType base) {
        Map<String, LivraisonType> livraisons = new LinkedHashMap<>();
        base.getLivraisons().getLivraison().forEach(l -> livraisons.put(l.getId(), l));
        List<Arrivage> resultat = new ArrayList<>();
        for (var reception : base.getReceptions().getReception()) {
            var livraison = livraisons.get(reception.getLivraisonRef());
            resultat.add(new Arrivage(reception.getId(), livraison.getPressoirRef(), livraison.getBenneRef(),
                    reception.getHeureArrivee(), livraison.getChargementLot(), reception.getPesee(),
                    reception.getControleEcart(), reception, null));
        }
        for (var reception : base.getReceptions().getReceptionHorsPlanning()) {
            resultat.add(new Arrivage(reception.getId(), reception.getPressoirRef(), reception.getBenneRef(),
                    reception.getHeureArrivee(), reception.getChargementLot(), reception.getPesee(),
                    reception.getControleEcart(), null, reception));
        }
        return resultat;
    }

    private record Arrivage(String id, String pressoir, String benne, XMLGregorianCalendar heure,
                            ChargementLotType chargement, PeseeType pesee, ControleEcartType controle,
                            ReceptionType planifiee, ReceptionHorsPlanningType horsPlanning) {
        BigDecimal ecart() {
            return pesee == null || chargement == null ? null : pesee.getPoidsNetKg().subtract(chargement.getPoidsAnnonceKg());
        }

        boolean utilisable() {
            return ecart() != null && (ecart().signum() == 0
                    || (controle != null && controle.getDecision() == DecisionEcartType.ACCEPTE));
        }
    }
}
