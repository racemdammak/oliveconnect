package tn.isims.oliveconnect;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tn.isims.oliveconnect.xml.DecisionEcartType;
import tn.isims.oliveconnect.xml.FicheTracabiliteType;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static tn.isims.oliveconnect.JaxbParcoursTest.form;

class TracabiliteTest {
    @TempDir Path home;

    @Test
    void bloqueUnEcartPuisRetraceDeuxOriginesApresRedemarrage() throws Exception {
        String production;
        try (var app = new OliveConnect(home)) {
            byte[] avant = app.exporterBase();
            assertThrows(IllegalArgumentException.class, () -> app.modifier("trituration", form("""
                    {"pressoir":"PRE-01","huile":"140","apports":{"REP-01":"485","REP-03":"280"}}
                    """)));
            assertThrows(IllegalArgumentException.class, () -> app.modifier("controle-ecart", form("""
                    {"id":"REP-01","decision":"accepte","motif":""}
                    """)));
            assertArrayEquals(avant, app.exporterBase());

            app.modifier("controle-ecart", form("""
                    {"id":"REP-01","decision":"accepte","motif":"Pesée à vide contrôlée, bon corrigé."}
                    """));
            app.modifier("trituration", form("""
                    {"pressoir":"PRE-01","huile":"140","apports":{"REP-01":"485","REP-03":"280"}}
                    """));
            production = Xml.select(new Xml().document(app.exporterBase()), "/oliveConnect/triturations/trituration")
                    .get(0).getAttribute("id");
            assertThrows(IllegalArgumentException.class, () -> app.modifier("trituration", form("""
                    {"pressoir":"PRE-01","huile":"1","apports":{"REP-01":"1"}}
                    """)));
        }
        try (var app = new OliveConnect(home)) {
            var xml = new Xml();
            var fiche = xml.read(xml.document(app.exporterTracabilite(production)), "ficheTracabilite",
                    FicheTracabiliteType.class);
            assertEquals(new BigDecimal("765"), fiche.getPoidsOlivesKg());
            assertEquals(List.of("Puits Nord", "Citerne Est"),
                    fiche.getOrigine().stream().map(o -> o.getParcelle()).toList());
            var origine = fiche.getOrigine().get(0);
            assertEquals("Amel Ben Salem", origine.getAgriculteur());
            assertEquals(new BigDecimal("-15"), origine.getEcartKg());
            assertEquals(DecisionEcartType.ACCEPTE, origine.getControleEcart().getDecision());
            assertEquals("Pesée à vide contrôlée, bon corrigé.", origine.getControleEcart().getMotif());
        }
    }

    @Test
    void rattacheUneSecondePortionSeulementAvecUnJustificatifEtSansDepasserLeLot() throws Exception {
        try (var app = new OliveConnect(home)) {
            app.modifier("pesee", form("""
                    {"id":"REP-02","brut":"455","tare":"175","qualite":"A"}
                    """));
            assertThrows(IllegalArgumentException.class, () -> triturerReceptionHorsPlanning(app, "10"));
            assertThrows(IllegalArgumentException.class, () -> rattacher(app, "281", "Bon signé"));
            assertThrows(IllegalArgumentException.class, () -> rattacher(app, "280", ""));
            rattacher(app, "280", "Bon de collecte signé par Amel Ben Salem.");
            triturerReceptionHorsPlanning(app, "100");
            triturerReceptionHorsPlanning(app, "180");
            assertThrows(IllegalArgumentException.class, () -> triturerReceptionHorsPlanning(app, "1"));
            var xml = new Xml();
            var base = xml.document(app.exporterBase());
            var production = Xml.select(base, "/oliveConnect/triturations/trituration").get(0).getAttribute("id");
            var fiche = xml.read(xml.document(app.exporterTracabilite(production)), "ficheTracabilite",
                    FicheTracabiliteType.class);
            var origine = fiche.getOrigine().get(0);
            assertEquals("LOT-01", origine.getLotRef());
            assertEquals("Bon de collecte signé par Amel Ben Salem.", origine.getJustificationOrigine());
            assertNull(origine.getLivraisonRef());
        }
    }

    @Test
    void refuseUnEcartEtReserveLaTriturationAuxReceptionsValidees() throws Exception {
        try (var app = new OliveConnect(home)) {
            app.modifier("controle-ecart", form("""
                    {"id":"REP-01","decision":"refuse","motif":"Poids annoncé non vérifiable sur le bon."}
                    """));
            assertThrows(IllegalArgumentException.class, () -> app.modifier("trituration", form("""
                    {"pressoir":"PRE-01","huile":"10","apports":{"REP-01":"100"}}
                    """)));
            assertThrows(IllegalArgumentException.class, () -> app.modifier("controle-ecart", form("""
                    {"id":"REP-01","decision":"accepte","motif":"Deuxième demande."}
                    """)));
        }
    }

    @Test
    void creeUnLotSurUneEtapeTermineeEtLeChargeSurSaTournee() throws Exception {
        try (var app = new OliveConnect(home)) {
            String date = Metier.today().toString();
            app.modifier("recolte", form("""
                    {"verger":"VER-01","type":"planifiee","date":"%s","quantite":"100"}
                    """.formatted(date)));
            var xml = new Xml();
            String recolte = dernierId(app, xml, "/oliveConnect/recoltes/recolte");
            app.modifier("tournee", form("""
                    {"recoltes":["%s"],"ressources":["RES-05"],"date":"%s","chef":"CE-01"}
                    """.formatted(recolte, date)));
            String tournee = dernierId(app, xml, "/oliveConnect/tournees/tournee");
            var lot = form("""
                    {"tournee":"%s","recolte":"%s","parcelle":"PAR-01","poids":"100"}
                    """.formatted(tournee, recolte));
            assertThrows(IllegalArgumentException.class, () -> app.modifier("lot", lot));
            app.modifier("tournee-suivre", form("""
                    {"id":"%s","recolte":"%s","avancement":"100","quantite":"100"}
                    """.formatted(tournee, recolte)));
            app.modifier("lot", lot);
            assertThrows(IllegalArgumentException.class, () -> app.modifier("lot", lot));
            String lotId = dernierId(app, xml, "/oliveConnect/lots/lot");
            app.modifier("livraison", form("""
                    {"tournee":"%s","benne":"RES-05","pressoir":"PRE-01","transporteur":"TR-01","arrivee":"%sT15:00"}
                    """.formatted(tournee, date)));
            String livraison = dernierId(app, xml, "/oliveConnect/livraisons/livraison");
            assertThrows(IllegalArgumentException.class, () -> app.modifier("chargement-lot", form("""
                    {"nature":"livraison","id":"%s","lot":"LOT-01","poids":"70"}
                    """.formatted(livraison))));
            app.modifier("chargement-lot", form("""
                    {"nature":"livraison","id":"%s","lot":"%s","poids":"70"}
                    """.formatted(livraison, lotId)));
            var noeud = Xml.byId(xml.document(app.exporterBase()), "/oliveConnect/livraisons/livraison", livraison);
            assertEquals(lotId, Xml.select(noeud, "chargementLot").get(0).getAttribute("lotRef"));
        }
    }

    private static String dernierId(OliveConnect app, Xml xml, String chemin) throws Exception {
        var elements = Xml.select(xml.document(app.exporterBase()), chemin);
        return elements.get(elements.size() - 1).getAttribute("id");
    }

    private static void rattacher(OliveConnect app, String poids, String justificatif) throws Exception {
        app.modifier("chargement-lot", form("""
                {"nature":"hors_planning","id":"REP-02","lot":"LOT-01","poids":"%s","justification":"%s"}
                """.formatted(poids, justificatif)));
    }

    private static void triturerReceptionHorsPlanning(OliveConnect app, String poids) throws Exception {
        app.modifier("trituration", form("""
                {"pressoir":"PRE-01","huile":"1","apports":{"REP-02":"%s"}}
                """.formatted(poids)));
    }
}
