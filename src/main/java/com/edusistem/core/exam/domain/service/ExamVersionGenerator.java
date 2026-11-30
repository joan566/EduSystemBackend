package com.edusistem.core.exam.domain.service;

import com.edusistem.core.exam.domain.entity.Exam;
import com.edusistem.core.exam.domain.entity.ExamVersion;
import com.edusistem.core.shared.domain.exceptions.InvalidRequestException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Genera las versiones de un examen. La A es siempre el orden original (coincide con el cuadernillo sin versiones);
 * las demás barajan preguntas y/u opciones procurando que ninguna se repita.
 */
public final class ExamVersionGenerator {

    private static final int ATTEMPTS = 20;

    private ExamVersionGenerator() {
    }

    public static List<ExamVersion> generate(Exam exam, int count, boolean shuffleQuestions, boolean shuffleOptions,
                                             Random random) {
        if (count < 2 || count > ExamVersion.MAX_VERSIONS) {
            throw new InvalidRequestException("INVALID_VERSION_COUNT",
                    "count must be between 2 and " + ExamVersion.MAX_VERSIONS);
        }
        if (!shuffleQuestions && !shuffleOptions) {
            throw new InvalidRequestException("INVALID_VERSION_OPTIONS",
                    "Shuffle the questions, the options or both to create different versions");
        }
        int n = exam.getNumberOfQuestions();
        int optionCount = exam.optionCount();
        List<ExamVersion> versions = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int v = 0; v < count; v++) {
            List<Integer> order = new ArrayList<>();
            List<String> options = new ArrayList<>();
            for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
                order = identity(n);
                if (v > 0 && shuffleQuestions) {
                    Collections.shuffle(order, random);
                }
                options = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    List<Character> letters = new ArrayList<>();
                    for (int o = 0; o < optionCount; o++) {
                        letters.add((char) ('A' + o));
                    }
                    if (v > 0 && shuffleOptions) {
                        Collections.shuffle(letters, random);
                    }
                    StringBuilder sb = new StringBuilder();
                    letters.forEach(sb::append);
                    options.add(sb.toString());
                }
                if (seen.add(order + "/" + options)) {
                    break;
                }
            }
            versions.add(ExamVersion.builder().examId(exam.getId()).code(ExamVersion.codeFor(v))
                    .questionOrder(order).optionOrders(options).build());
        }
        return versions;
    }

    private static List<Integer> identity(int n) {
        List<Integer> list = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            list.add(i);
        }
        return list;
    }
}
