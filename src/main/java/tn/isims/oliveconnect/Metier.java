package tn.isims.oliveconnect;

import tn.isims.oliveconnect.xml.*;

import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

final class Metier {
    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final Set<StatutRecolteType> DEMANDES = Set.of(StatutRecolteType.PLANIFIEE, StatutRecolteType.URGENTE);
    private static final Set<StatutAlerteType> ALERTES_OUVERTES = Set.of(StatutAlerteType.NOUVELLE, StatutAlerteType.EN_COURS);

    private Metier() {}

    static LocalDate today() {
        return LocalDate.now(TUNIS);
    }

    static XMLGregorianCalendar now() {
        return calendar(OffsetDateTime.now(TUNIS).truncatedTo(ChronoUnit.SECONDS)
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
    }

    static XMLGregorianCalendar calendar(String value) {
        return DatatypeFactory.newDefaultInstance().newXMLGregorianCalendar(value);
    }

    static String id(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase(Locale.ROOT);
    }

    static <T> T find(Collection<T> values, Function<T, String> key, String id) {
        return values.stream().filter(value -> Objects.equals(key.apply(value), id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("L’enregistrement sélectionné est introuvable."));
    }

    static VergerType verger(OliveConnectType base, String id) {
        var vergers = base.getReferentiels().getVergers();
        return find(vergers == null ? List.of() : vergers.getVerger(), VergerType::getId, id);
    }

    static void alerte(OliveConnectType base, Formulaire form) {
        var verger = verger(base, form.text("verger"));
        var type = form.choice("type", TypeAlerteType::fromValue, EnumSet.allOf(TypeAlerteType.class));
        var alertes = base.getAlertes().getAlerte();
        if (alertes.stream().anyMatch(a -> a.getVergerRef().equals(verger.getId())
                && a.getType() == type && ALERTES_OUVERTES.contains(a.getStatut()))) {
            throw new IllegalArgumentException("Une alerte du même type est déjà ouverte sur ce verger.");
        }
        var alerte = new AlerteType();
        alerte.setId(id("ALT"));
        alerte.setVergerRef(verger.getId());
        alerte.setAgriculteurRef(verger.getAgriculteurRef());
        alerte.setType(type);
        alerte.setStatut(StatutAlerteType.NOUVELLE);
        alerte.setHorodatage(now());
        alerte.setPosition(verger.getPosition());
        alerte.setDescription(form.text("description"));
        alertes.add(alerte);
    }

    static void traiterAlerte(AlerteType alerte, Formulaire form) {
        if (!ALERTES_OUVERTES.contains(alerte.getStatut())) {
            throw new IllegalArgumentException("Cette alerte est déjà clôturée.");
        }
        alerte.setStatut(form.choice("statut", StatutAlerteType::fromValue,
                Set.of(StatutAlerteType.EN_COURS, StatutAlerteType.TRAITEE, StatutAlerteType.REJETEE)));
        alerte.setDecision(form.text("decision"));
    }

    static PeseeType pesee(PeseeType previous, Formulaire form) {
        if (previous != null) {
            throw new IllegalArgumentException("La pesée est déjà enregistrée.");
        }
        var brut = form.number("brut", true);
        var tare = form.number("tare", false);
        if (brut.compareTo(tare) <= 0) {
            throw new IllegalArgumentException("Le poids brut doit être supérieur à la tare.");
        }
        var pesee = new PeseeType();
        pesee.setPoidsBrutKg(brut);
        pesee.setTareKg(tare);
        pesee.setPoidsNetKg(brut.subtract(tare));
        pesee.setQualite(form.choice("qualite", QualiteType::fromValue, Set.of(QualiteType.A, QualiteType.B, QualiteType.C)));
        String observation = form.optional("observation");
        if (!observation.isEmpty()) {
            pesee.setObservation(observation);
        }
        return pesee;
    }

    static void nouveauVerger(OliveConnectType base, Formulaire form) {
        String proprietaire = form.choice("agriculteur", base.getComptes().getCompte().stream()
                .filter(c -> c.getProfil() == ProfilType.AGRICULTEUR)
                .map(CompteType::getId).collect(Collectors.toSet()));
        var refs = base.getReferentiels();
        var varietes = refs.getVarietes();
        var variete = find(varietes == null ? List.of() : varietes.getVariete(), VarieteType::getId, form.text("variete"));
        var verger = new VergerType();
        verger.setId(id("VER"));
        verger.setAgriculteurRef(proprietaire);
        verger.setNom(form.text("nom"));
        verger.setLocalite(form.text("localite"));
        verger.setPosition(position(form));

        var parcelle = new ParcelleType();
        parcelle.setId(id("PAR"));
        parcelle.setVarieteRef(variete.getId());
        parcelle.setNom(form.text("parcelle"));
        parcelle.setSuperficieHa(form.number("superficie", true));
        verger.getParcelle().add(parcelle);
        if (refs.getVergers() == null) {
            refs.setVergers(new VergersType());
        }
        refs.getVergers().getVerger().add(verger);
    }

    private static PositionType position(Formulaire form) {
        var position = new PositionType();
        position.setLatitude(form.number("latitude", -90, 90, false));
        position.setLongitude(form.number("longitude", -180, 180, false));
        return position;
    }

    static void recolte(OliveConnectType base, Formulaire form) {
        var verger = verger(base, form.text("verger"));
        var type = form.choice("type", TypeRecolteType::fromValue, EnumSet.allOf(TypeRecolteType.class));
        LocalDate date = type == TypeRecolteType.URGENTE ? today() : dateSouhaitee(form);
        var recoltes = base.getRecoltes().getRecolte();
        if (recoltes.stream().anyMatch(r -> r.getVergerRef().equals(verger.getId())
                && (DEMANDES.contains(r.getStatut()) || r.getStatut() == StatutRecolteType.EN_COURS))) {
            throw new IllegalArgumentException("Ce verger a déjà une récolte active.");
        }
        var recolte = new RecolteType();
        recolte.setId(id("REC"));
        recolte.setVergerRef(verger.getId());
        recolte.setType(type);
        recolte.setStatut(StatutRecolteType.fromValue(type.value()));
        recolte.setDateDeclaration(now());
        recolte.setDateSouhaitee(calendar(date.toString()));
        recolte.setQuantiteEstimeeKg(form.number("quantite", true));
        recoltes.add(recolte);
    }

    private static LocalDate dateSouhaitee(Formulaire form) {
        var date = form.day();
        if (date.isBefore(today())) {
            throw new IllegalArgumentException("La date souhaitée doit être aujourd’hui ou plus tard.");
        }
        return date;
    }

    static void modifierRecolte(OliveConnectType base, Formulaire form) {
        var recolte = find(base.getRecoltes().getRecolte(), RecolteType::getId, form.text("id"));
        var tournees = tourneesRecolte(base, recolte.getId());
        if (!DEMANDES.contains(recolte.getStatut()) || tournees.stream().anyMatch(t ->
                t.getStatut() == StatutTourneeType.EN_COURS || t.getStatut() == StatutTourneeType.TERMINEE)) {
            throw new IllegalArgumentException("Cette récolte ne peut plus être modifiée.");
        }
        String operation = form.choice("operation", Set.of("modifier", "annuler", "refuser"));
        if (operation.equals("modifier")) {
            if (recolte.getType() == TypeRecolteType.PLANIFIEE) {
                recolte.setDateSouhaitee(calendar(dateSouhaitee(form).toString()));
            }
            recolte.setQuantiteEstimeeKg(form.number("quantite", true));
            return;
        }
        for (var tournee : tournees) {
            if (tournee.getEtape().size() == 1) {
                tournee.setStatut(StatutTourneeType.ANNULEE);
            } else {
                tournee.getEtape().removeIf(e -> e.getRecolteRef().equals(recolte.getId()));
            }
        }
        if (operation.equals("refuser")) {
            recolte.setStatut(StatutRecolteType.REFUSEE);
            recolte.setMotifRefus(form.text("motif"));
        } else {
            recolte.setStatut(StatutRecolteType.ANNULEE);
        }
    }

    private static List<TourneeType> tourneesRecolte(OliveConnectType base, String id) {
        return base.getTournees().getTournee().stream()
                .filter(t -> t.getStatut() != StatutTourneeType.ANNULEE)
                .filter(t -> t.getEtape().stream().anyMatch(e -> e.getRecolteRef().equals(id))).toList();
    }

    private static List<RessourceType> ressources(OliveConnectType base) {
        var sources = base.getReferentiels().getRessources();
        return sources == null ? List.of() : sources.getOuvrierOrTracteurOrBenne();
    }

    static BenneType benne(OliveConnectType base, String id) {
        var bennes = ressources(base).stream().filter(BenneType.class::isInstance).map(BenneType.class::cast).toList();
        return find(bennes, BenneType::getId, id);
    }

    static PressoirType pressoir(OliveConnectType base, String id) {
        var pressoirs = base.getReferentiels().getPressoirs();
        return find(pressoirs == null ? List.of() : pressoirs.getPressoir(), PressoirType::getId, id);
    }

    private static boolean affectee(TourneeType tournee, String id) {
        return tournee.getAffectation().stream().anyMatch(a -> a.getRessourceRef().equals(id));
    }

    private static boolean tourneeActive(TourneeType tournee, String date) {
        return tournee.getDate().toXMLFormat().equals(date)
                && tournee.getStatut() != StatutTourneeType.ANNULEE
                && tournee.getStatut() != StatutTourneeType.TERMINEE;
    }

    private static Optional<CalendrierRessourcesType.Journee> journee(OliveConnectType base, String id, String date) {
        var calendrier = base.getCalendrierRessources();
        return calendrier == null ? Optional.empty() : calendrier.getJournee().stream()
                .filter(j -> j.getRessourceRef().equals(id) && j.getDate().toXMLFormat().equals(date)).findFirst();
    }

    static void tournee(OliveConnectType base, Formulaire form) {
        var recoltes = form.selection("recoltes", true);
        var ressources = form.selection("ressources", false);
        LocalDate date = form.day();
        if (date.isBefore(today())) {
            throw new IllegalArgumentException("La date de tournée ne peut pas être passée.");
        }
        String dateXml = date.toString();
        var chef = find(base.getComptes().getCompte(), CompteType::getId, form.text("chef"));
        if (chef.getProfil() != ProfilType.CHEF_EQUIPE) {
            throw new IllegalArgumentException("Sélectionnez un chef d’équipe.");
        }
        var tournees = base.getTournees().getTournee();
        var actives = tournees.stream().filter(t -> tourneeActive(t, dateXml)).toList();
        if (actives.stream().anyMatch(t -> t.getChefEquipeRef().equals(chef.getId()))) {
            throw new IllegalArgumentException("Le chef d’équipe est déjà affecté à cette date.");
        }
        var tournee = new TourneeType();
        tournee.setId(id("TOU"));
        tournee.setChefEquipeRef(chef.getId());
        tournee.setDate(calendar(dateXml));
        tournee.setStatut(StatutTourneeType.PLANIFIEE);
        for (String id : recoltes) {
            var recolte = find(base.getRecoltes().getRecolte(), RecolteType::getId, id);
            if (!DEMANDES.contains(recolte.getStatut()) || !tourneesRecolte(base, id).isEmpty()) {
                throw new IllegalArgumentException("Une des récoltes est déjà affectée ou clôturée.");
            }
            var etape = new EtapeType();
            etape.setRecolteRef(id);
            etape.setStatut(StatutEtapeType.A_FAIRE);
            etape.setAvancementPct(BigDecimal.ZERO);
            etape.setQuantiteRecolteeKg(BigDecimal.ZERO);
            tournee.getEtape().add(etape);
        }
        for (String id : ressources) {
            var ressource = find(ressources(base), RessourceType::getId, id);
            var statut = journee(base, id, dateXml).map(CalendrierRessourcesType.Journee::getStatut)
                    .orElse(ressource.getStatut());
            if (statut != StatutRessourceType.DISPONIBLE || actives.stream().anyMatch(t -> affectee(t, id))) {
                throw new IllegalArgumentException("Ressource indisponible : " + ressource.getLibelle() + ".");
            }
            var affectation = new AffectationType();
            affectation.setRessourceRef(id);
            tournee.getAffectation().add(affectation);
        }
        tournees.add(tournee);
    }

    static void suivreTournee(OliveConnectType base, Formulaire form) {
        var tournee = find(base.getTournees().getTournee(), TourneeType::getId, form.text("id"));
        var statut = tournee.getStatut();
        if (statut == StatutTourneeType.ANNULEE || statut == StatutTourneeType.TERMINEE) {
            throw new IllegalArgumentException("Cette tournée est clôturée.");
        }
        if (form.optional("operation").equals("annuler")) {
            if (statut == StatutTourneeType.EN_COURS) {
                throw new IllegalArgumentException("Une tournée en cours ne peut plus être annulée.");
            }
            tournee.setStatut(StatutTourneeType.ANNULEE);
            return;
        }
        String id = form.text("recolte");
        var etape = tournee.getEtape().stream()
                .filter(e -> e.getRecolteRef().equals(id) && e.getStatut() != StatutEtapeType.TERMINEE)
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Cette étape est introuvable ou terminée."));
        var avancement = form.number("avancement", 0, 100, true);
        var quantite = form.number("quantite", false);
        if (avancement.compareTo(etape.getAvancementPct()) < 0 || quantite.compareTo(etape.getQuantiteRecolteeKg()) < 0) {
            throw new IllegalArgumentException("L’avancement et le poids cumulé doivent progresser.");
        }
        boolean complete = avancement.compareTo(BigDecimal.valueOf(100)) == 0;
        etape.setAvancementPct(avancement);
        etape.setQuantiteRecolteeKg(quantite);
        etape.setStatut(complete ? StatutEtapeType.TERMINEE : StatutEtapeType.EN_COURS);
        var recolte = find(base.getRecoltes().getRecolte(), RecolteType::getId, id);
        recolte.setStatut(complete ? StatutRecolteType.TERMINEE : StatutRecolteType.EN_COURS);
        tournee.setStatut(tournee.getEtape().stream().allMatch(e -> e.getStatut() == StatutEtapeType.TERMINEE)
                ? StatutTourneeType.TERMINEE : StatutTourneeType.EN_COURS);
    }

    static void calendrier(OliveConnectType base, Formulaire form) {
        var ressource = find(ressources(base), RessourceType::getId, form.text("ressource"));
        String date = form.day().toString();
        var statut = form.choice("statut", StatutRessourceType::fromValue, EnumSet.allOf(StatutRessourceType.class));
        if (base.getCalendrierRessources() == null) {
            base.setCalendrierRessources(new CalendrierRessourcesType());
        }
        var existante = journee(base, ressource.getId(), date);
        if (existante.isPresent()) {
            existante.get().setStatut(statut);
            return;
        }
        var journee = new CalendrierRessourcesType.Journee();
        journee.setDate(calendar(date));
        journee.setRessourceRef(ressource.getId());
        journee.setStatut(statut);
        base.getCalendrierRessources().getJournee().add(journee);
    }

    static void livraison(OliveConnectType base, Formulaire form) {
        var tournee = find(base.getTournees().getTournee(), TourneeType::getId, form.text("tournee"));
        if (tournee.getStatut() != StatutTourneeType.TERMINEE) {
            throw new IllegalArgumentException("Sélectionnez une tournée terminée.");
        }
        var benne = benne(base, form.text("benne"));
        if (!affectee(tournee, benne.getId())) {
            throw new IllegalArgumentException("La benne doit être affectée à la tournée.");
        }
        var livraisons = base.getLivraisons().getLivraison();
        if (livraisons.stream().anyMatch(l -> l.getTourneeRef().equals(tournee.getId()) && l.getBenneRef().equals(benne.getId()))) {
            throw new IllegalArgumentException("Une livraison existe déjà pour cette benne et cette tournée.");
        }
        var pressoir = pressoir(base, form.text("pressoir"));
        var transporteur = find(base.getComptes().getCompte(), CompteType::getId, form.text("transporteur"));
        if (transporteur.getProfil() != ProfilType.TRANSPORTEUR) {
            throw new IllegalArgumentException("Sélectionnez un transporteur.");
        }
        String valeur = form.text("arrivee");
        OffsetDateTime arrivee;
        try {
            arrivee = OffsetDateTime.parse(valeur);
        } catch (DateTimeParseException absentOuInvalide) {
            try {
                arrivee = LocalDateTime.parse(valeur).atZone(TUNIS).toOffsetDateTime();
            } catch (DateTimeParseException invalide) {
                throw new IllegalArgumentException("Saisissez une date et une heure valides.");
            }
        }
        var dateTournee = tournee.getDate();
        if (arrivee.toLocalDate().isBefore(LocalDate.of(dateTournee.getYear(), dateTournee.getMonth(), dateTournee.getDay()))) {
            throw new IllegalArgumentException("La livraison doit suivre la date de la tournée.");
        }
        var livraison = new LivraisonType();
        livraison.setId(id("LIV"));
        livraison.setTourneeRef(tournee.getId());
        livraison.setBenneRef(benne.getId());
        livraison.setPressoirRef(pressoir.getId());
        livraison.setTransporteurRef(transporteur.getId());
        livraison.setStatut(StatutLivraisonType.AFFECTEE);
        livraison.setHeureArriveePrevue(calendar(arrivee.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)));
        livraisons.add(livraison);
    }

    static void suivreLivraison(OliveConnectType base, Formulaire form) {
        var livraison = find(base.getLivraisons().getLivraison(), LivraisonType::getId, form.text("id"));
        Set<StatutLivraisonType> suivants = switch (livraison.getStatut()) {
            case AFFECTEE -> Set.of(StatutLivraisonType.EN_ROUTE);
            case EN_ROUTE -> Set.of(StatutLivraisonType.RETARDEE, StatutLivraisonType.LIVREE);
            case RETARDEE -> Set.of(StatutLivraisonType.EN_ROUTE, StatutLivraisonType.LIVREE);
            default -> Set.of();
        };
        var statut = form.choice("statut", StatutLivraisonType::fromValue, suivants);
        if (statut == StatutLivraisonType.RETARDEE) {
            livraison.setMotifRetard(form.text("motif"));
        }
        livraison.setStatut(statut);
    }

    static void incident(OliveConnectType base, Formulaire form) {
        var livraison = find(base.getLivraisons().getLivraison(), LivraisonType::getId, form.text("livraison"));
        if (livraison.getStatut() != StatutLivraisonType.EN_ROUTE && livraison.getStatut() != StatutLivraisonType.RETARDEE) {
            throw new IllegalArgumentException("Le signalement concerne une livraison en cours.");
        }
        var incident = new IncidentType();
        incident.setId(id("INC"));
        incident.setLivraisonRef(livraison.getId());
        incident.setType(form.choice("type", TypeIncidentType::fromValue, EnumSet.allOf(TypeIncidentType.class)));
        incident.setHorodatage(now());
        incident.setPosition(position(form));
        incident.setDescription(form.text("description"));
        if (base.getIncidents() == null) {
            base.setIncidents(new IncidentsType());
        }
        base.getIncidents().getIncident().add(incident);
    }

    static void reception(OliveConnectType base, Formulaire form) {
        String type = form.choice("type", Set.of("planifiee", "hors_planning"));
        var receptions = base.getReceptions();
        String reserve = form.optional("reserve");
        if (type.equals("planifiee")) {
            var livraison = find(base.getLivraisons().getLivraison(), LivraisonType::getId, form.text("livraison"));
            if (livraison.getStatut() != StatutLivraisonType.LIVREE || receptions.getReception().stream()
                    .anyMatch(r -> r.getLivraisonRef().equals(livraison.getId()))) {
                throw new IllegalArgumentException("La livraison doit être livrée et en attente de réception.");
            }
            var reception = new ReceptionType();
            reception.setId(id("REP"));
            reception.setLivraisonRef(livraison.getId());
            reception.setHeureArrivee(now());
            reception.setReserve(reserve.isEmpty() ? null : reserve);
            receptions.getReception().add(reception);
        } else {
            var benne = benne(base, form.text("benne"));
            var pressoir = pressoir(base, form.text("pressoir"));
            var reception = new ReceptionHorsPlanningType();
            reception.setId(id("REP"));
            reception.setBenneRef(benne.getId());
            reception.setPressoirRef(pressoir.getId());
            reception.setHeureArrivee(now());
            reception.setMotif(form.text("motif"));
            reception.setReserve(reserve.isEmpty() ? null : reserve);
            receptions.getReceptionHorsPlanning().add(reception);
        }
    }

}
