package tn.isims.oliveconnect;

import com.sun.net.httpserver.HttpExchange;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

final class Acces {
    static final String ADMIN = "admin";
    static final Duration DUREE = Duration.ofHours(8);
    private static final String COOKIE = "oliveconnect_session";
    private static final SecureRandom ALEA = new SecureRandom();
    private static final Base64.Encoder ENCODEUR = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODEUR = Base64.getUrlDecoder();
    private static final Empreinte INCONNUE = new Empreinte(aleatoire(16), aleatoire(32));

    record Compte(String id, String nom, String profil) {
        boolean admin() {
            return profil.equals("administrateur");
        }
    }

    record Session(String compte, Instant expiration) {}
    private record Empreinte(byte[] sel, byte[] valeur) {}

    private final Path dossier;
    private final boolean demo;
    private final Map<String, Empreinte> demonstration = new HashMap<>();
    private final Map<String, Session> sessions = new HashMap<>();

    Acces(Path home, boolean demo) {
        this.dossier = home.resolve("acces");
        this.demo = demo;
    }

    String preparerDemo(String id) {
        String mot = ENCODEUR.encodeToString(aleatoire(12));
        demonstration.put(id, empreinte(mot.toCharArray()));
        return mot;
    }

    void configurer(String id) throws IOException {
        var console = System.console();
        if (console == null) throw new IllegalArgumentException("Ouvrez un terminal interactif pour configurer le mot de passe.");
        char[] mot = console.readPassword("Mot de passe pour %s (12 caractères minimum) : ", id);
        char[] confirmation = console.readPassword("Confirmez le mot de passe : ");
        try {
            if (mot == null || mot.length < 12 || mot.length > 256 || !Arrays.equals(mot, confirmation)) {
                throw new IllegalArgumentException("Mot de passe invalide ou confirmation différente.");
            }
            enregistrer(id, mot);
        } finally {
            if (mot != null) Arrays.fill(mot, '\0');
            if (confirmation != null) Arrays.fill(confirmation, '\0');
        }
    }

    void definirMotDePasse(String id, Formulaire form) throws IOException {
        var champ = form.data().path("motDePasse");
        if (!champ.isTextual() || champ.textValue().length() < 12 || champ.textValue().length() > 256
                || champ.textValue().isBlank()) {
            throw new IllegalArgumentException("Saisissez un mot de passe de 12 à 256 caractères.");
        }
        char[] mot = champ.textValue().toCharArray();
        try {
            enregistrer(id, mot);
        } finally {
            Arrays.fill(mot, '\0');
        }
    }

    private synchronized void enregistrer(String id, char[] mot) throws IOException {
        Empreinte resultat = empreinte(mot);
        if (demo) {
            demonstration.put(id, resultat);
        } else {
            Files.createDirectories(dossier);
            Path temporaire = Files.createTempFile(dossier, ".empreinte-", ".tmp");
            try {
                Files.writeString(temporaire, ENCODEUR.encodeToString(resultat.sel) + ":" + ENCODEUR.encodeToString(resultat.valeur));
                Files.move(temporaire, dossier.resolve(id), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporaire);
            }
        }
        revoquerSessions(id);
    }

    synchronized void revoquerSessions(String id) {
        sessions.values().removeIf(session -> session.compte().equals(id));
    }

    synchronized boolean authentifier(String id, String mot) throws IOException {
        if (mot.length() > 256) return false;
        Empreinte enregistree = id.matches("[A-Za-z0-9_-]{1,64}") ? lire(id) : null;
        Empreinte cible = enregistree == null ? INCONNUE : enregistree;
        char[] caracteres = mot.toCharArray();
        try {
            boolean identique = MessageDigest.isEqual(cible.valeur, deriver(caracteres, cible.sel));
            return enregistree != null && identique;
        } finally {
            Arrays.fill(caracteres, '\0');
        }
    }

    private Empreinte lire(String id) throws IOException {
        if (demo) return demonstration.get(id);
        try {
            String[] champs = Files.readString(dossier.resolve(id)).strip().split(":", -1);
            if (champs.length != 2) throw new IOException("Fichier d’accès invalide.");
            return new Empreinte(DECODEUR.decode(champs[0]), DECODEUR.decode(champs[1]));
        } catch (NoSuchFileException absent) {
            return null;
        } catch (IllegalArgumentException invalide) {
            throw new IOException("Fichier d’accès invalide.", invalide);
        }
    }

    synchronized void ouvrir(HttpExchange exchange, String id) {
        Instant maintenant = Instant.now();
        sessions.values().removeIf(s -> !s.expiration().isAfter(maintenant));
        sessions.remove(jeton(exchange));
        String token = ENCODEUR.encodeToString(aleatoire(32));
        sessions.put(token, new Session(id, maintenant.plus(DUREE)));
        cookie(exchange, token, DUREE.toSeconds());
    }

    synchronized String compte(HttpExchange exchange) {
        String token = jeton(exchange);
        Session session = sessions.get(token);
        if (session == null) return null;
        if (session.expiration().isAfter(Instant.now())) return session.compte();
        sessions.remove(token);
        return null;
    }

    synchronized void fermer(HttpExchange exchange) {
        sessions.remove(jeton(exchange));
        cookie(exchange, "", 0);
    }

    private static String jeton(HttpExchange exchange) {
        String cookies = exchange.getRequestHeaders().getFirst("Cookie");
        if (cookies != null) {
            for (String champ : cookies.split(";")) {
                String valeur = champ.strip();
                if (valeur.startsWith(COOKIE + "=")) return valeur.substring(COOKIE.length() + 1);
            }
        }
        return "";
    }

    private static void cookie(HttpExchange exchange, String valeur, long duree) {
        exchange.getResponseHeaders().set("Set-Cookie",
                COOKIE + "=" + valeur + "; Path=/; Max-Age=" + duree + "; HttpOnly; SameSite=Strict");
    }

    private static Empreinte empreinte(char[] mot) {
        byte[] sel = aleatoire(16);
        return new Empreinte(sel, deriver(mot, sel));
    }

    private static byte[] deriver(char[] mot, byte[] sel) {
        var parametres = new PBEKeySpec(mot, sel, 600_000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(parametres).getEncoded();
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Le générateur de mot de passe est indisponible.", error);
        } finally {
            parametres.clearPassword();
        }
    }

    private static byte[] aleatoire(int taille) {
        byte[] octets = new byte[taille];
        ALEA.nextBytes(octets);
        return octets;
    }
}
