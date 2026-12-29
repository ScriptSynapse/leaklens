package com.leaklens.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ValueKindTest {

    @ParameterizedTest
    @CsvSource({
        "${DB_PASSWORD}, REFERENCE",
        "$DB_PASSWORD, REFERENCE",
        "%DB_PASSWORD%, REFERENCE",
        "{{ vault_password }}, REFERENCE",
        "process.env.API_KEY, REFERENCE",
        "!vault, REFERENCE",
        "your-api-key, PLACEHOLDER",
        "<password>, PLACEHOLDER",
        "xxxxxxxx, PLACEHOLDER",
        "null, PLACEHOLDER",
        "AKIAIOSFODNN7EXAMPLE, PLACEHOLDER",
        "Must contain a symbol, ORDINARY_TEXT",
        "(?:db|sql)password, ORDINARY_TEXT",
        "Contrase\\u00F1a de {0}, ORDINARY_TEXT",
        "\\uBE44\\uBC00:, ORDINARY_TEXT",
        "\u8F38\u5165, ORDINARY_TEXT",
        "changeme, POSSIBLE_SECRET",
        "Tr4vel!Mug92, POSSIBLE_SECRET",
        "pa$$w0rd, POSSIBLE_SECRET"
    })
    void recognisesValuesThatAreNotSecrets(String value, ValueKind expected) {
        assertEquals(expected, ValueKind.of(value));
    }
}
