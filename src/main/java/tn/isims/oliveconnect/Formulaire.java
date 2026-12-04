package tn.isims.oliveconnect;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Function;

record Formulaire(JsonNode data) {
    Formulaire {
        if (data == null || !data.isObject()) {
            throw new IllegalArgumentException("Le formulaire est invalide.");
        }
    }

    String text(String name) {
        String value = optional(name);
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Complétez tous les champs obligatoires.");
        }
        return value;
    }

    String optional(String name) {
        JsonNode value = data.get(name);
        if (value == null) {
            return "";
        }
        if (!value.isTextual()) {
            throw new IllegalArgumentException("Format de champ invalide.");
        }
        return value.textValue().strip();
    }

    <T> T choice(String name, Function<String, T> convert, Set<T> allowed) {
        String submitted = text(name);
        T value;
        try {
            value = convert.apply(submitted);
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("Sélectionnez une valeur disponible.");
        }
        if (!allowed.contains(value)) {
            throw new IllegalArgumentException("Sélectionnez une valeur disponible.");
        }
        return value;
    }

    String choice(String name, Set<String> allowed) {
        return choice(name, Function.identity(), allowed);
    }

    BigDecimal number(String name, boolean positive) {
        return number(name, 0, 1_000_000_000, positive);
    }

    BigDecimal number(String name, int minimum, int maximum, boolean positive) {
        BigDecimal value;
        try {
            value = new BigDecimal(text(name).replace(',', '.'));
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Saisissez un nombre valide.");
        }
        if (value.compareTo(BigDecimal.valueOf(minimum)) < 0
                || value.compareTo(BigDecimal.valueOf(maximum)) > 0
                || value.scale() > 8 || (positive && value.signum() == 0)) {
            throw new IllegalArgumentException("La valeur numérique est hors limites.");
        }
        if (value.scale() < 0) {
            return value.signum() == 0 ? BigDecimal.ZERO : value.setScale(0);
        }
        return value;
    }

    LocalDate day() {
        return parseDay(text("date"));
    }

    static LocalDate parseDay(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException error) {
            throw new IllegalArgumentException("Saisissez une date valide.");
        }
    }

    Set<String> selection(String name, boolean required) {
        JsonNode values = data.get(name);
        if (values == null && !required) {
            return Set.of();
        }
        if (values == null || !values.isArray() || (required && values.isEmpty())) {
            throw new IllegalArgumentException("Sélectionnez au moins une récolte et vérifiez les ressources.");
        }
        Set<String> ids = new LinkedHashSet<>();
        for (JsonNode value : values) {
            if (!value.isTextual()) {
                throw new IllegalArgumentException("Sélectionnez au moins une récolte et vérifiez les ressources.");
            }
            ids.add(value.textValue());
        }
        return ids;
    }
}
