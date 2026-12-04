package tn.isims.oliveconnect;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tn.isims.oliveconnect.xml.AlerteType;
import tn.isims.oliveconnect.xml.PeseeType;
import tn.isims.oliveconnect.xml.StatutAlerteType;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class JaxbParcoursTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    @TempDir Path home;

    @Test
    void exporteEtRelitUneAlerteTraiteeEtUnePesee() throws Exception {
        var xml = new Xml();
        var example = xml.document(Xml.resource("/xml/oliveconnect.xml"));
        String verger = Xml.select(example, "/oliveConnect/referentiels/vergers/verger").get(0).getAttribute("id");
        String reception = Xml.select(example, "/oliveConnect/receptions/*[not(pesee)]").get(0).getAttribute("id");
        String alerte;
        try (var app = new OliveConnect(home)) {
            app.modifier("alerte", form("""
                    {"verger":"%s","type":"autre","description":"Contrôle terrain"}
                    """.formatted(verger)));
            var state = xml.document(app.exporterBase());
            alerte = Xml.select(state, "/oliveConnect/alertes/alerte[description='Contrôle terrain']")
                    .get(0).getAttribute("id");
            app.modifier("alerte-traiter", form("""
                    {"id":"%s","statut":"traitee","decision":"Vérifiée"}
                    """.formatted(alerte)));
            assertThrows(IllegalArgumentException.class, () -> app.modifier("pesee", form("""
                    {"id":"%s","brut":"900","tare":"900","qualite":"A"}
                    """.formatted(reception))));
            app.modifier("pesee", form("""
                    {"id":"%s","brut":"900","tare":"180","qualite":"A"}
                    """.formatted(reception)));
        }
        try (var app = new OliveConnect(home)) {
            var objet = xml.read(xml.document(app.exporterObjet("alerte", alerte)), "alerte", AlerteType.class);
            assertEquals(StatutAlerteType.TRAITEE, objet.getStatut());
            assertEquals("Vérifiée", objet.getDecision());
            var poids = xml.read(xml.document(app.exporterObjet("pesee", reception)), "pesee", PeseeType.class);
            assertEquals(720, poids.getPoidsNetKg().intValueExact());
        }
    }

    static Formulaire form(String json) throws Exception {
        return new Formulaire(JSON.readTree(json));
    }
}
