package com.edusistem.core.exam.application.use_case.service;

import com.edusistem.core.audit.domain.enums.AuditAction;
import com.edusistem.core.audit.domain.inputports.RecordAuditUseCase;
import com.edusistem.core.audit.domain.vo.AuditTarget;
import com.edusistem.core.exam.application.use_case.dtos.ExamCommands;
import com.edusistem.core.exam.domain.entity.Exam;
import com.edusistem.core.exam.domain.entity.ExamQuestion;
import com.edusistem.core.exam.domain.entity.ExamQuestionOption;
import com.edusistem.core.exam.domain.inputports.GenerateQuestionsUseCase;
import com.edusistem.core.shared.domain.exceptions.DomainException;
import com.edusistem.core.shared.domain.exceptions.InvalidRequestException;
import com.edusistem.core.shared.domain.exceptions.ServiceUnavailableException;
import com.edusistem.core.shared.domain.outputports.TextGenerationPort;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Preguntas de selección múltiple con única respuesta generadas por IA a partir de un tema y, si se da, del material
 * de clase. Las opciones se barajan aquí para que la respuesta correcta quede repartida entre A, B, C...
 */
public class QuestionGenerationService implements GenerateQuestionsUseCase {

    static final int MAX_QUESTIONS = 30;
    static final int MAX_SOURCE_CHARS = 20_000;

    static final String SYSTEM_PROMPT = """
            Eres un docente experto que redacta preguntas de selección múltiple con única respuesta (estilo pruebas \
            Saber / ICFES) para colegios de Colombia, en español.

            Reglas para cada pregunta:
            - Un enunciado claro y autocontenido, apropiado para el grado indicado. Puede incluir un contexto breve.
            - Exactamente el número de opciones pedido, todas plausibles, de longitud parecida y sin "todas las \
            anteriores" ni "ninguna de las anteriores".
            - Una sola opción correcta, indicada por su posición (0 es la primera).
            - Si se da material de clase, las preguntas deben poder responderse con ese material; no uses datos que \
            no estén en él.
            - Varía lo que se evalúa (comprensión, aplicación, análisis) según la dificultad pedida.
            - No repitas preguntas ni des la respuesta en el enunciado.
            """;

    private final TextGenerationPort ai;
    private final RecordAuditUseCase audit;
    private final Random random;

    public QuestionGenerationService(TextGenerationPort ai, RecordAuditUseCase audit) {
        this(ai, audit, new SecureRandom());
    }

    QuestionGenerationService(TextGenerationPort ai, RecordAuditUseCase audit, Random random) {
        this.ai = ai;
        this.audit = audit;
        this.random = random;
    }

    /** Respuesta estructurada que se pide al modelo. */
    public record GeneratedQuestions(List<GeneratedQuestion> questions) {
    }

    public record GeneratedQuestion(String statement, List<String> options, int correctOptionIndex) {
    }

    @Override
    public List<ExamCommands.QuestionInput> generate(ExamCommands.GenerateQuestions command) {
        String topic = command.topic() == null ? "" : command.topic().trim();
        if (topic.isEmpty() || topic.length() > 300) {
            throw new InvalidRequestException("INVALID_TOPIC", "topic is required (up to 300 characters)");
        }
        if (command.numberOfQuestions() < 1 || command.numberOfQuestions() > MAX_QUESTIONS) {
            throw new InvalidRequestException("INVALID_NUMBER_OF_QUESTIONS",
                    "numberOfQuestions must be between 1 and " + MAX_QUESTIONS);
        }
        if (command.optionCount() < Exam.MIN_OPTIONS || command.optionCount() > Exam.MAX_OPTIONS) {
            throw new InvalidRequestException("INVALID_OPTIONS",
                    "optionCount must be between " + Exam.MIN_OPTIONS + " and " + Exam.MAX_OPTIONS);
        }
        if (command.sourceText() != null && command.sourceText().length() > MAX_SOURCE_CHARS) {
            throw new InvalidRequestException("SOURCE_TOO_LONG",
                    "sourceText must have at most " + MAX_SOURCE_CHARS + " characters");
        }
        GeneratedQuestions answer = ai.generate(new TextGenerationPort.Request(SYSTEM_PROMPT, userPrompt(command, topic),
                16_000), GeneratedQuestions.class);
        List<ExamCommands.QuestionInput> questions = toInputs(answer, command.numberOfQuestions(), command.optionCount());
        String label = AuditTarget.label("Preguntas con IA", topic.length() > 200 ? topic.substring(0, 200) : topic);
        audit.success(command.teacherId(), AuditAction.CREATE, new AuditTarget("QuestionDrafts", null, null, label),
                questions.size() + " question draft(s)");
        return questions;
    }

    private static String userPrompt(ExamCommands.GenerateQuestions c, String topic) {
        StringBuilder sb = new StringBuilder();
        sb.append("Tema: ").append(topic).append('\n');
        if (c.subjectName() != null && !c.subjectName().isBlank()) {
            sb.append("Asignatura: ").append(c.subjectName().trim()).append('\n');
        }
        if (c.gradeLevel() != null && !c.gradeLevel().isBlank()) {
            sb.append("Grado: ").append(c.gradeLevel().trim()).append('\n');
        }
        sb.append("Dificultad: ").append(switch (c.difficulty() == null ? "MIXED" : c.difficulty().toUpperCase()) {
            case "BASIC" -> "básica (reconocer y comprender)";
            case "ADVANCED" -> "alta (analizar, aplicar en situaciones nuevas)";
            default -> "mixta (de básica a alta)";
        }).append('\n');
        sb.append("Número de preguntas: ").append(c.numberOfQuestions()).append('\n');
        sb.append("Opciones por pregunta: ").append(c.optionCount()).append('\n');
        if (c.sourceText() != null && !c.sourceText().isBlank()) {
            sb.append("\nMaterial de clase:\n<material>\n").append(c.sourceText().trim()).append("\n</material>\n");
        }
        return sb.toString();
    }

    /** Valida la respuesta del modelo con las mismas reglas que un examen y baraja las opciones. */
    private List<ExamCommands.QuestionInput> toInputs(GeneratedQuestions answer, int wanted, int optionCount) {
        if (answer == null || answer.questions() == null || answer.questions().isEmpty()) {
            throw new ServiceUnavailableException("AI_UNAVAILABLE", "The AI assistant returned no questions");
        }
        List<ExamCommands.QuestionInput> inputs = new ArrayList<>();
        for (GeneratedQuestion q : answer.questions()) {
            if (inputs.size() == wanted) {
                break;
            }
            if (q == null || q.statement() == null || q.statement().isBlank() || q.options() == null
                    || q.options().size() != optionCount || q.correctOptionIndex() < 0
                    || q.correctOptionIndex() >= optionCount
                    || q.options().stream().anyMatch(o -> o == null || o.isBlank())) {
                continue; // se descarta la pregunta mal formada
            }
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < optionCount; i++) {
                order.add(i);
            }
            Collections.shuffle(order, random);
            List<ExamCommands.OptionInput> options = new ArrayList<>();
            String correct = null;
            for (int i = 0; i < optionCount; i++) {
                String letter = String.valueOf((char) ('A' + i));
                int source = order.get(i);
                options.add(new ExamCommands.OptionInput(letter, q.options().get(source).trim()));
                if (source == q.correctOptionIndex()) {
                    correct = letter;
                }
            }
            inputs.add(new ExamCommands.QuestionInput(inputs.size() + 1, q.statement().trim(), correct, null, options));
        }
        if (inputs.isEmpty()) {
            throw new ServiceUnavailableException("AI_UNAVAILABLE", "The AI assistant returned no valid questions");
        }
        validate(inputs);
        return inputs;
    }

    private static void validate(List<ExamCommands.QuestionInput> inputs) {
        List<ExamQuestion> questions = inputs.stream().map(in -> ExamQuestion.builder()
                .questionNumber(in.questionNumber()).statement(in.statement()).correctOption(in.correctOption())
                .points(BigDecimal.ONE).options(in.options().stream().map(o -> ExamQuestionOption.builder()
                        .optionLetter(o.letter()).optionText(o.text()).build()).toList()).build()).toList();
        try {
            new Exam().replaceQuestions(new ArrayList<>(questions));
        } catch (DomainException e) {
            throw new ServiceUnavailableException("AI_UNAVAILABLE", "The AI assistant returned invalid questions");
        }
    }
}
