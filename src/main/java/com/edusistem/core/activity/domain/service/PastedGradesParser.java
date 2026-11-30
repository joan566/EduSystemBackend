package com.edusistem.core.activity.domain.service;

import com.edusistem.core.shared.domain.exceptions.InvalidRequestException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Interpreta notas pegadas desde una hoja de cálculo. Dos formatos (no se mezclan):
 * <ul>
 *   <li>Una columna: una nota por línea en el orden de la lista del grupo (apellido, nombre). Una línea vacía deja a
 *       ese estudiante sin cambios. El número de líneas debe coincidir con el de estudiantes, para no correr las
 *       notas de un estudiante a otro.</li>
 *   <li>Dos columnas (separadas por tabulador o punto y coma): código o documento del estudiante y nota, en
 *       cualquier orden de filas.</li>
 * </ul>
 * Acepta coma decimal ("4,5") y una fila de encabezado en el formato de dos columnas.
 */
public final class PastedGradesParser {

    private static final Pattern SEPARATOR = Pattern.compile("[\\t;]");
    public static final int MAX_LINES = 500;

    private PastedGradesParser() {
    }

    /** Una línea interpretada: {@code key} nulo en el formato de una columna; {@code grade} nulo = sin cambios. */
    public record Line(int lineNumber, String key, BigDecimal grade) {
    }

    public record Result(boolean keyed, List<Line> lines) {
    }

    public static Result parse(String text) {
        if (text == null || text.isBlank()) {
            throw new InvalidRequestException("PASTE_EMPTY", "Paste at least one grade");
        }
        List<String> rows = new ArrayList<>(Arrays.asList(text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)));
        while (!rows.isEmpty() && rows.get(rows.size() - 1).isBlank()) {
            rows.remove(rows.size() - 1); // las hojas de cálculo suelen añadir un salto de línea final
        }
        if (rows.size() > MAX_LINES) {
            throw new InvalidRequestException("PASTE_TOO_LARGE", "Paste at most " + MAX_LINES + " lines");
        }
        boolean keyed = rows.stream().anyMatch(r -> SEPARATOR.matcher(r.trim()).find());
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            String row = rows.get(i).trim();
            int lineNumber = i + 1;
            if (!keyed) {
                lines.add(new Line(lineNumber, null, row.isEmpty() ? null : number(row, lineNumber)));
                continue;
            }
            if (row.isEmpty()) {
                continue;
            }
            String[] cells = SEPARATOR.split(row, -1);
            if (cells.length < 2) {
                throw new InvalidRequestException("PASTE_INVALID_LINE",
                        "Line " + lineNumber + ": expected the student code and the grade");
            }
            String key = cells[0].trim();
            String value = cells[1].trim();
            if (lineNumber == 1 && rows.size() > 1 && !looksNumeric(value)) {
                continue; // encabezado ("Código; Nota")
            }
            if (key.isEmpty()) {
                throw new InvalidRequestException("PASTE_INVALID_LINE", "Line " + lineNumber + ": missing student code");
            }
            lines.add(new Line(lineNumber, key, value.isEmpty() ? null : number(value, lineNumber)));
        }
        if (keyed && lines.isEmpty()) {
            throw new InvalidRequestException("PASTE_EMPTY", "Paste at least one student code and grade");
        }
        return new Result(keyed, lines);
    }

    private static boolean looksNumeric(String value) {
        return value.isEmpty() || value.replace(',', '.').matches("-?\\d+(\\.\\d+)?");
    }

    private static BigDecimal number(String value, int lineNumber) {
        try {
            return new BigDecimal(value.replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new InvalidRequestException("PASTE_INVALID_GRADE",
                    "Line " + lineNumber + ": \"" + value + "\" is not a number");
        }
    }
}
