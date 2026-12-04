package tn.isims.oliveconnect;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class EchangesXmlTest {
    @TempDir Path home;

    @Test
    void fusionneLesFluxEtConserveLaBaseSiUneReferenceEstInvalide() throws Exception {
        byte[] referentiels = exemple("referentiels.xml");
        byte[] dynamiques = exemple("donnees-dynamiques.xml");
        var xml = new Xml();
        try (var app = new OliveConnect(home)) {
            app.importer(referentiels, "referentiels.xml", false);
            app.importer(dynamiques, "donnees-dynamiques.xml", false);
        }
        try (var app = new OliveConnect(home)) {
            app.importer(referentiels, "referentiels.xml", true);
            app.importer(dynamiques, "donnees-dynamiques.xml", true);
        }
        try (var app = new OliveConnect(home)) {
            app.importer(referentiels, "referentiels.xml", true);
            app.importer(dynamiques, "donnees-dynamiques.xml", true);
            byte[] avant = app.exporterBase();
            var document = xml.document(avant);
            assertEquals(4, Xml.select(document, "/oliveConnect/journalImports/import").size());
            assertEquals(1, Xml.select(document, "/oliveConnect/referentiels/ressources/benne[@id='RES-04']").size());
            assertEquals(1, Xml.select(document, "/oliveConnect/donneesDynamiques/mesuresMeteo/mesureMeteo[@id='MET-01']").size());

            byte[] mauvaiseReference = Xml.utf8(new String(dynamiques, java.nio.charset.StandardCharsets.UTF_8)
                    .replace("VER-02", "VER-99"));
            assertThrows(IllegalArgumentException.class,
                    () -> app.importer(mauvaiseReference, "donnees-dynamiques.xml", false));
            assertThrows(IllegalArgumentException.class,
                    () -> app.importer(Xml.utf8("<!DOCTYPE referentiels><referentiels/>"), "referentiels.xml", false));
            assertArrayEquals(avant, app.exporterBase());
        }
    }

    @Test
    void selectionneLesEtapesTermineesSurUnePeriodeInclusive() throws Exception {
        try (var app = new OliveConnect(home)) {
            var jour = LocalDate.of(2026, 11, 21);
            var rapport = new Xml().document(app.rapport(jour, jour));
            var rendement = Xml.select(rapport, "/rapportRendements/rendement/rendementKgHa").get(0);
            assertEquals(325, new java.math.BigDecimal(rendement.getTextContent()).intValueExact());
            assertThrows(IllegalArgumentException.class, () -> app.rapport(jour.plusDays(1), jour.plusDays(1)));
            assertThrows(IllegalArgumentException.class, () -> app.rapport(jour.plusDays(1), jour));
        }
    }

    private static byte[] exemple(String filename) throws Exception {
        return Files.readAllBytes(Path.of("bd-xml", filename));
    }
}
