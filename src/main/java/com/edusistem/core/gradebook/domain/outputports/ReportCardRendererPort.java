package com.edusistem.core.gradebook.domain.outputports;

import com.edusistem.core.gradebook.domain.vo.ReportCardData;
import java.util.List;

public interface ReportCardRendererPort {

    /** Un PDF con el boletín de cada estudiante (cada uno empieza en una página nueva). */
    byte[] render(List<ReportCardData> cards);
}
