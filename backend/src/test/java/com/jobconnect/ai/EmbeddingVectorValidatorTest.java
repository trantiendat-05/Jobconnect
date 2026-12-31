package com.jobconnect.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EmbeddingVectorValidatorTest {
    @Test void normalizesWithoutMutatingProviderVector() {
        float[] original = {3, 4};
        assertArrayEquals(new float[]{0.6f, 0.8f}, EmbeddingVectorValidator.normalize(original, 2), 0.00001f);
        assertArrayEquals(new float[]{3, 4}, original);
    }

    @Test void rejectsNullIncorrectDimensionsAndZeroVectors() {
        assertThrows(IllegalArgumentException.class, () -> EmbeddingVectorValidator.normalize(null, 768));
        assertThrows(IllegalArgumentException.class, () -> EmbeddingVectorValidator.normalize(new float[3072], 768));
        assertThrows(IllegalArgumentException.class, () -> EmbeddingVectorValidator.normalize(new float[768], 768));
    }

    @Test void rejectsNonFiniteValues() {
        assertThrows(IllegalArgumentException.class, () -> EmbeddingVectorValidator.normalize(new float[]{Float.NaN}, 1));
        assertThrows(IllegalArgumentException.class, () -> EmbeddingVectorValidator.normalize(new float[]{Float.POSITIVE_INFINITY}, 1));
    }

    @Test void avoidsOverflowWhenCalculatingNorm() {
        float[] vector = EmbeddingVectorValidator.normalize(new float[]{Float.MAX_VALUE, Float.MAX_VALUE}, 2);
        assertEquals(1.0, (double) vector[0] * vector[0] + (double) vector[1] * vector[1], 0.00001);
    }
}
