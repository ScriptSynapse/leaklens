package com.leaklens.detection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.leaklens.SyntheticSecrets;

class EntropyTest {

    @Test
    void measuresBitsPerCharacter() {
        assertEquals(0, Entropy.bitsPerCharacter(""), 0.001);
        assertEquals(0, Entropy.bitsPerCharacter("aaaa"), 0.001);
        assertEquals(1, Entropy.bitsPerCharacter("abab"), 0.001);
        assertEquals(4, Entropy.bitsPerCharacter("0123456789abcdef"), 0.001);
    }

    @Test
    void recognisesGeneratedValues() {
        assertTrue(Entropy.looksRandom(SyntheticSecrets.RANDOM_TEXT));
        assertTrue(Entropy.looksRandom("9f3c1ab27e" + "d84056bb19" + "ce73fa0d2864"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "short1A",
        "com.example.service.UserAccountManager",
        "this-is-a-long-css-class-name-2",
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789",
        "PBEWithHmacSHA256AndAES_256",
        "TLS_DH_anon_WITH_AES_256_GCM_SHA384",
        "138180668098951153520073867485154268803366",
        "123e4567-e89b-12d3-a456-426614174000",
        "00000000000000000000000000000000"
    })
    void rejectsOrdinaryValues(String value) {
        assertFalse(Entropy.looksRandom(value));
    }
}
