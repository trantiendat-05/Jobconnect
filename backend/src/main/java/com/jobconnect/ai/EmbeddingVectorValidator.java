package com.jobconnect.ai;

/** Validates the contract before a provider vector can enter the reviewed pgvector schema. */
public final class EmbeddingVectorValidator {
    private EmbeddingVectorValidator() { }

    public static float[] normalize(float[] vector, int expectedDimensions) {
        if (vector == null || vector.length != expectedDimensions || expectedDimensions < 1) {
            throw new IllegalArgumentException("Embedding dimension does not match the configured schema");
        }
        double squaredNorm = 0;
        for (float value : vector) {
            if (!Float.isFinite(value)) throw new IllegalArgumentException("Embedding contains non-finite values");
            squaredNorm += (double) value * value;
        }
        if (squaredNorm == 0) throw new IllegalArgumentException("Embedding must not be a zero vector");
        double norm = Math.sqrt(squaredNorm);
        float[] normalized = new float[vector.length];
        for (int i = 0; i < vector.length; i++) normalized[i] = (float) (vector[i] / norm);
        return normalized;
    }
}
