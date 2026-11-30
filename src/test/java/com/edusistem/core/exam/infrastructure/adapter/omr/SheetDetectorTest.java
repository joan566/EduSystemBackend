package com.edusistem.core.exam.infrastructure.adapter.omr;

import static org.assertj.core.api.Assertions.assertThat;

import com.edusistem.core.exam.domain.vo.AnswerSheetLayout;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

class SheetDetectorTest {

    @Test
    void detectsFourMarkersWhenPerspectiveWidensTheBottomLeftMarker() {
        BufferedImage scan = new BufferedImage(1421, 2000, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = scan.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, scan.getWidth(), scan.getHeight());
        graphics.setColor(Color.BLACK);
        graphics.fillRect(65, 65, 70, 70);
        graphics.fillRect(1300, 80, 40, 40);
        graphics.fillRect(1305, 1860, 35, 35);
        graphics.fillRect(70, 1865, 66, 30);
        graphics.fillRect(0, 1878, scan.getWidth(), 3);
        graphics.dispose();

        AnswerSheetLayout layout = new AnswerSheetLayout(6, 4);
        Homography homography = new SheetDetector().detect(GrayImage.from(scan, 2000), layout);
        double[][] expected = {{100, 100}, {1320, 100}, {1322.5, 1877.5}, {103, 1880}};
        for (int i = 0; i < layout.markers().size(); i++) {
            var marker = layout.markers().get(i);
            double[] mapped = homography.map(marker.centerX(), marker.centerY());
            assertThat(Math.hypot(mapped[0] - expected[i][0], mapped[1] - expected[i][1])).isLessThan(2);
        }
    }
}
