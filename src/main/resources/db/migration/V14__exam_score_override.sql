-- Nota final fijada a mano por el docente, expresada como puntuación equivalente sobre el máximo de la evaluación.
-- Nula = la nota sale de las respuestas. El gradebook y la nota del periodo usan coalesce(score_override, score).
ALTER TABLE exam_submissions ADD COLUMN score_override numeric(10, 4);
