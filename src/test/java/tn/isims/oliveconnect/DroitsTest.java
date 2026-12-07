package tn.isims.oliveconnect;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;
import static tn.isims.oliveconnect.JaxbParcoursTest.form;

class DroitsTest {
    @TempDir Path home;

    @Test
    void agriculteurLimiteAuxRecoltesDeSesVergers() throws Exception {
        try (var app = new OliveConnect(home)) {
            var amel = app.compte("AG-01");
            var hatem = app.compte("AG-02");
            assertThrows(Droits.Refus.class, () -> app.modifier(hatem, "recolte", form("""
                    {"verger":"VER-01","type":"urgente","quantite":"120"}
                    """)));
            app.modifier(amel, "recolte", form("""
                    {"verger":"VER-01","type":"urgente","quantite":"120"}
                    """));
            JsonNode etat = new ObjectMapper().valueToTree(app.etat(amel));
            assertTrue(ids(etat.get("recoltes")).contains("REC-01"));
            assertFalse(ids(etat.get("recoltes")).contains("REC-02"));
            assertFalse(etat.has("receptions"));
            String id = StreamSupport.stream(etat.get("recoltes").spliterator(), false)
                    .filter(r -> r.get("statut").asText().equals("urgente")).findFirst().orElseThrow().get("id").asText();
            assertThrows(Droits.Refus.class, () -> app.modifier(hatem, "recolte-modifier",
                    form("""
                            {"operation":"annuler","id":"%s"}
                            """.formatted(id))));
            assertThrows(Droits.Refus.class, () -> app.modifier(amel, "recolte-modifier",
                    form("""
                            {"operation":"refuser","id":"%s","motif":"hors périmètre"}
                            """.formatted(id))));
        }
    }

    @Test
    void chefLimiteAuxTourneesQuiLuiSontAffectees() throws Exception {
        try (var app = new OliveConnect(home)) {
            var chef = app.compte("CE-01");
            JsonNode etat = new ObjectMapper().valueToTree(app.etat(chef));
            assertEquals(List.of("TOU-01"), ids(etat.get("tournees")));
            assertEquals(List.of("REC-01"), ids(etat.get("recoltes")));
            assertFalse(etat.has("livraisons"));
            assertThrows(Droits.Refus.class, () -> app.modifier(chef, "tournee-suivre", form("""
                    {"id":"TOU-02","recolte":"REC-02","avancement":"10","quantite":"10"}
                    """)));
            assertThrows(Droits.Refus.class, () -> app.modifier(chef, "tournee-suivre", form("""
                    {"id":"TOU-01","operation":"annuler"}
                    """)));
        }
    }

    @Test
    void transporteurLimiteAuxLivraisonsQuiLuiSontAffectees() throws Exception {
        try (var app = new OliveConnect(home)) {
            var titulaire = app.compte("TR-01");
            var autre = new Acces.Compte("TR-02", "Autre transporteur", "transporteur");
            JsonNode etat = new ObjectMapper().valueToTree(app.etat(titulaire));
            assertEquals(List.of("LIV-01", "LIV-02"), ids(etat.get("livraisons")));
            assertFalse(etat.has("recoltes"));
            assertTrue(((List<?>) app.etat(autre).get("livraisons")).isEmpty());
            assertThrows(Droits.Refus.class, () -> app.modifier(autre, "incident", form("""
                    {"livraison":"LIV-01"}
                    """)));
            assertThrows(Droits.Refus.class, () -> app.modifier(autre, "livraison-suivre", form("""
                    {"id":"LIV-01","statut":"livree"}
                    """)));
        }
    }

    private static List<String> ids(JsonNode lignes) {
        return StreamSupport.stream(lignes.spliterator(), false).map(l -> l.get("id").asText()).toList();
    }
}
