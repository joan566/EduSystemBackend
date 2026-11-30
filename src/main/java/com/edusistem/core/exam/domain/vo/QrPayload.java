package com.edusistem.core.exam.domain.vo;

import com.edusistem.core.shared.domain.exceptions.BusinessRuleException;
import java.util.regex.Pattern;

/**
 * Contenido versionado del QR de la hoja. {@code EDU1|examId|studentCode} para exámenes de una sola versión y
 * {@code EDU2|examId|versionCode|studentCode} para exámenes con versiones (A, B, C, D). Solo identifica examen,
 * versión y estudiante; no incluye datos personales, correo ni credenciales. {@code versionCode} es nulo en EDU1.
 */
public record QrPayload(String version, long examId, String studentCode, String versionCode) {

    public static final String SINGLE_VERSION = "EDU1";
    public static final String WITH_VERSION = "EDU2";
    /** Se mantiene por compatibilidad: el formato de las hojas sin versiones. */
    public static final String CURRENT_VERSION = SINGLE_VERSION;
    private static final Pattern NUMBER = Pattern.compile("\\d{1,18}");
    private static final Pattern VERSION_CODE = Pattern.compile("[A-Z]");

    public static String encode(long examId, String studentCode) {
        return SINGLE_VERSION + "|" + examId + "|" + studentCode;
    }

    public static String encode(long examId, String studentCode, String versionCode) {
        return versionCode == null ? encode(examId, studentCode)
                : WITH_VERSION + "|" + examId + "|" + versionCode + "|" + studentCode;
    }

    public static QrPayload parse(String raw) {
        if (raw == null) {
            throw invalid();
        }
        String text = raw.trim();
        if (text.startsWith(WITH_VERSION + "|")) {
            String[] parts = text.split("\\|", 4);
            if (parts.length != 4 || !NUMBER.matcher(parts[1]).matches() || !VERSION_CODE.matcher(parts[2]).matches()
                    || !validCode(parts[3])) {
                throw invalid();
            }
            return new QrPayload(parts[0], Long.parseLong(parts[1]), parts[3], parts[2]);
        }
        String[] parts = text.split("\\|", 3);
        if (parts.length != 3 || !SINGLE_VERSION.equals(parts[0]) || !NUMBER.matcher(parts[1]).matches()
                || !validCode(parts[2])) {
            throw invalid();
        }
        return new QrPayload(parts[0], Long.parseLong(parts[1]), parts[2], null);
    }

    private static boolean validCode(String code) {
        return !code.isBlank() && code.length() <= 50;
    }

    private static BusinessRuleException invalid() {
        return new BusinessRuleException("INVALID_QR", "The QR code is not a valid EduSistem answer sheet code");
    }
}
