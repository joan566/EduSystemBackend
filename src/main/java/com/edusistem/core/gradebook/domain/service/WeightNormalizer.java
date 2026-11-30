package com.edusistem.core.gradebook.domain.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Lleva pesos cualesquiera a enteros positivos que suman exactamente 100 (método del mayor resto). */
public final class WeightNormalizer {

    private WeightNormalizer() {
    }

    public static List<BigDecimal> toHundred(List<Integer> raw) {
        int n = raw.size();
        List<Integer> base = new ArrayList<>();
        double total = raw.stream().mapToInt(w -> Math.max(w == null ? 0 : w, 0)).sum();
        if (total <= 0) {
            total = n;
            raw = java.util.Collections.nCopies(n, 1);
        }
        double[] exact = new double[n];
        int assigned = 0;
        for (int i = 0; i < n; i++) {
            exact[i] = Math.max(raw.get(i) == null ? 0 : raw.get(i), 0) * 100.0 / total;
            int floor = Math.max((int) Math.floor(exact[i]), 1);
            base.add(floor);
            assigned += floor;
        }
        while (assigned < 100) {
            int best = 0;
            for (int i = 1; i < n; i++) {
                if (exact[i] - base.get(i) > exact[best] - base.get(best)) {
                    best = i;
                }
            }
            base.set(best, base.get(best) + 1);
            assigned++;
        }
        while (assigned > 100) {
            int largest = 0;
            for (int i = 1; i < n; i++) {
                if (base.get(i) > base.get(largest)) {
                    largest = i;
                }
            }
            base.set(largest, base.get(largest) - 1);
            assigned--;
        }
        return base.stream().map(BigDecimal::valueOf).toList();
    }
}
