package com.edusistem.core.exam.domain.outputports;

import com.edusistem.core.exam.domain.vo.AnswerSheetData;
import com.edusistem.core.exam.domain.vo.QuestionBookletData;
import java.util.List;

public interface AnswerSheetRendererPort {

    /** Genera un PDF con una hoja (página) por elemento. */
    default byte[] render(List<AnswerSheetData> sheets) {
        return render(sheets, null);
    }

    /**
     * Genera un PDF con una hoja por elemento; detrás de cada hoja va su cuadernillo ({@link AnswerSheetData#booklet()})
     * o, si no tiene, {@code booklet} cuando no es nulo (cada estudiante recibe su juego completo).
     */
    byte[] render(List<AnswerSheetData> sheets, QuestionBookletData booklet);

    /** Genera solo el cuadernillo de preguntas. */
    byte[] renderBooklet(QuestionBookletData booklet);
}
