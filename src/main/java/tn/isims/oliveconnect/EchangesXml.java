package tn.isims.oliveconnect;

import org.w3c.dom.Document;
import tn.isims.oliveconnect.xml.*;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

final class EchangesXml {
    private EchangesXml() {}

    static boolean importer(Xml xml, OliveConnectType base, byte[] content, String filename, boolean automatique) {
        byte[] empreinte = automatique ? empreinte(content) : null;
        var journal = base.getJournalImports();
        if (automatique && journal != null) {
            var imports = journal.getImport();
            for (int i = imports.size() - 1; i >= 0; i--) {
                var dernier = imports.get(i);
                if (filename.equals(dernier.getFichier()) && dernier.getEmpreinte() != null) {
                    if (Arrays.equals(empreinte, dernier.getEmpreinte())) {
                        return false;
                    }
                    break;
                }
            }
        }
        var document = xml.document(content);
        String type = document.getDocumentElement().getTagName();
        switch (type) {
            case "referentiels" -> fusionnerReferentiels(base.getReferentiels(),
                    xml.read(document, type, ReferentielsType.class));
            case "donneesDynamiques" -> fusionnerDonnees(base.getDonneesDynamiques(),
                    xml.read(document, type, DonneesDynamiquesType.class));
            default -> throw new IllegalArgumentException("Racine non prise en charge : " + type + ".");
        }
        var entree = new JournalImportsType.Import();
        entree.setHorodatage(Metier.now());
        entree.setFichier(filename);
        entree.setType(type);
        entree.setNombreEnregistrements(BigInteger.valueOf(Xml.select(document, "/*/*/*").size()));
        entree.setEmpreinte(empreinte);
        if (journal == null) {
            journal = new JournalImportsType();
            base.setJournalImports(journal);
        }
        journal.getImport().add(entree);
        return true;
    }

    private static void fusionnerReferentiels(ReferentielsType base, ReferentielsType flux) {
        base.setVarietes(fusionner(base.getVarietes(), flux.getVarietes(), VarietesType::getVariete, VarieteType::getId));
        base.setVergers(fusionner(base.getVergers(), flux.getVergers(), VergersType::getVerger, VergerType::getId));
        base.setRessources(fusionner(base.getRessources(), flux.getRessources(), RessourcesType::getOuvrierOrTracteurOrBenne,
                r -> r.getClass().getName() + ":" + r.getId()));
        base.setPressoirs(fusionner(base.getPressoirs(), flux.getPressoirs(), PressoirsType::getPressoir, PressoirType::getId));
    }

    private static void fusionnerDonnees(DonneesDynamiquesType base, DonneesDynamiquesType flux) {
        base.setMesuresMeteo(fusionner(base.getMesuresMeteo(), flux.getMesuresMeteo(),
                MesuresMeteoType::getMesureMeteo, MesureMeteoType::getId));
        base.setMesuresMaturite(fusionner(base.getMesuresMaturite(), flux.getMesuresMaturite(),
                MesuresMaturiteType::getMesureMaturite, MesureMaturiteType::getId));
        base.setCapacitesPressoir(fusionner(base.getCapacitesPressoir(), flux.getCapacitesPressoir(),
                CapacitesPressoirType::getCapacitePressoir, CapacitePressoirType::getId));
    }

    private static <G, T> G fusionner(G base, G flux, Function<G, List<T>> liste, Function<T, String> cle) {
        if (base == null) {
            return flux;
        }
        if (flux == null) {
            return base;
        }
        List<T> existants = liste.apply(base);
        Map<String, T> fusion = new LinkedHashMap<>();
        existants.forEach(value -> fusion.put(cle.apply(value), value));
        liste.apply(flux).forEach(value -> fusion.put(cle.apply(value), value));
        existants.clear();
        existants.addAll(fusion.values());
        return base;
    }

    private static byte[] empreinte(byte[] content) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(content);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    static RapportRendementsType rapport(Document document, OliveConnectType base, LocalDate du, LocalDate au) {
        if (du.isAfter(au)) {
            throw new IllegalArgumentException("La date de début doit précéder ou égaler la date de fin.");
        }
        Map<String, String> vergerParRecolte = new HashMap<>();
        for (var recolte : base.getRecoltes().getRecolte()) {
            vergerParRecolte.put(recolte.getId(), recolte.getVergerRef());
        }
        Map<String, BigDecimal> quantites = new HashMap<>();
        for (var etape : Xml.select(document, "/oliveConnect/tournees/tournee/etape[statut = 'terminee']")) {
            var date = LocalDate.from(DateTimeFormatter.ISO_DATE.parse(
                    Xml.select(etape.getParentNode(), "date").get(0).getTextContent().strip()));
            if (!date.isBefore(du) && !date.isAfter(au)) {
                var quantite = new BigDecimal(Xml.select(etape, "quantiteRecolteeKg").get(0).getTextContent().strip());
                quantites.merge(vergerParRecolte.get(etape.getAttribute("recolteRef")), quantite, BigDecimal::add);
            }
        }
        if (quantites.isEmpty()) {
            throw new IllegalArgumentException("Aucune étape terminée sur la période demandée.");
        }
        var rapport = new RapportRendementsType();
        rapport.setDu(Metier.calendar(du.toString()));
        rapport.setAu(Metier.calendar(au.toString()));
        var vergers = base.getReferentiels().getVergers().getVerger().stream()
                .sorted(Comparator.comparing(VergerType::getId)).toList();
        for (var verger : vergers) {
            var quantite = quantites.get(verger.getId());
            if (quantite == null) {
                continue;
            }
            var surface = verger.getParcelle().stream().map(ParcelleType::getSuperficieHa)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            var rendement = new RapportRendementsType.Rendement();
            rendement.setVergerRef(verger.getId());
            rendement.setNomVerger(verger.getNom());
            rendement.setSuperficieHa(surface);
            rendement.setQuantiteRecolteeKg(quantite);
            rendement.setRendementKgHa(quantite.divide(surface, 2, RoundingMode.HALF_UP));
            rapport.getRendement().add(rendement);
        }
        return rapport;
    }
}
