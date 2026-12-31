package com.jobconnect.ai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class JobiAiPropertiesTest {
    private JobiAiProperties valid() {
        JobiAiProperties settings = new JobiAiProperties();
        settings.setApiKey("unit-test-credential");
        settings.setFreeTierConfirmed(true);
        return settings;
    }

    @Test void approvedDefaultsAreExplicitAndAiIsDisabled() {
        var settings = valid();
        assertFalse(settings.isEnabled());
        assertEquals(20, settings.getTurnsPerDay());
        assertEquals(5, settings.getRetrievalTopK());
        assertEquals(30, settings.getHistoryRetentionDays());
        assertEquals(768, settings.getEmbeddingDimensions());
        assertDoesNotThrow(settings::validateForUse);
        assertFalse(settings.toString().contains("unit-test-credential"));
    }

    @Test void refusesUnconfirmedBillingTierWithoutLeakingKey() {
        var settings = valid();
        settings.setFreeTierConfirmed(false);
        var error = assertThrows(IllegalStateException.class, settings::validateForUse);
        assertFalse(error.getMessage().contains(settings.getApiKey()));
    }

    @Test void refusesMissingKey() {
        var settings = valid();
        settings.setApiKey(" ");
        assertThrows(IllegalStateException.class, settings::validateForUse);
    }

    @ParameterizedTest @ValueSource(strings = {"gemini-4-carbon", "latest", "gemini-pro", ""})
    void refusesUnreviewedChatModel(String model) {
        var settings = valid();
        settings.setChatModel(model);
        assertThrows(IllegalStateException.class, settings::validateForUse);
    }

    @Test void refusesDifferentEmbeddingContract() {
        var settings = valid();
        settings.setEmbeddingModel("gemini-embedding-2");
        assertThrows(IllegalStateException.class, settings::validateForUse);
        settings.setEmbeddingModel("gemini-embedding-001");
        settings.setEmbeddingDimensions(3072);
        assertThrows(IllegalStateException.class, settings::validateForUse);
    }

    @Test void allowsConfiguredDailyLimitAndTopKButNotInvalidValues() {
        var settings = valid();
        settings.setTurnsPerDay(10);
        settings.setRetrievalTopK(3);
        assertDoesNotThrow(settings::validateForUse);
        settings.setTurnsPerDay(0);
        assertThrows(IllegalStateException.class, settings::validateForUse);
        settings.setTurnsPerDay(20);
        settings.setRetrievalTopK(21);
        assertThrows(IllegalStateException.class, settings::validateForUse);
    }
}
