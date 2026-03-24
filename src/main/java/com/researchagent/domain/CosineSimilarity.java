package com.researchagent.domain;

final class CosineSimilarity {

    private CosineSimilarity() {
    }

    static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length == 0 || b.length == 0) {
            return 0.0;
        }
        int n = Math.min(a.length, b.length);
        double dot = 0.0;
        double na = 0.0;
        double nb = 0.0;
        for (int i = 0; i < n; i++) {
            double x = a[i];
            double y = b[i];
            dot += x * y;
            na += x * x;
            nb += y * y;
        }
        double den = Math.sqrt(na) * Math.sqrt(nb);
        if (den < 1e-9) {
            return 0.0;
        }
        return dot / den;
    }
}
