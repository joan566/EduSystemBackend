package com.edusistem.core.exam.infrastructure.adapter.omr;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BubbleReaderTest {

    @Test
    void printedInkCommonToTheRowIsRemoved() {
        double[][] fills = BubbleReader.compensatePrintedInk(new double[][]{{0.08, 0.90, 0.10, 0.08}});
        assertThat(fills[0][0]).isZero();
        assertThat(fills[0][1]).isCloseTo(0.82, org.assertj.core.data.Offset.offset(1e-9));
    }

    @Test
    void aRowWithEveryOptionFilledKeepsItsMarks() {
        double[][] fills = BubbleReader.compensatePrintedInk(new double[][]{{0.95, 0.92, 0.97, 0.90}, {0.9, 0.88}});
        for (double[] row : fills) {
            for (double fill : row) {
                assertThat(fill).isGreaterThan(0.7); // sigue siendo una marca múltiple, no una fila vacía
            }
        }
    }
}
