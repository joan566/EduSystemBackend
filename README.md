# EduSistem Backend

API REST para una plataforma de gestión académica orientada a docentes. Permite administrar estudiantes, grupos, asignaturas, periodos académicos, evaluaciones, calificaciones, actividades y asistencia. También incluye generación de hojas de respuesta, calificación automática de exámenes de selección múltiple, importación y exportación de archivos Excel y auditoría de operaciones.

## Tecnologías

- Java 21
- Spring Boot 3.5
- Maven
- PostgreSQL
- Flyway para las migraciones de base de datos
- Spring Data JPA
- JWT para autenticación
- OpenAPI / Swagger UI para explorar la API

## Funcionalidades principales

- **Gestión académica:** estudiantes, grados, grupos, asignaturas, periodos académicos y asignaciones docentes.
- **Evaluaciones y calificaciones:** configuración de escalas y ponderaciones, registro de evaluaciones y cálculo de notas del periodo.
- **Exámenes de selección múltiple:** importación de preguntas desde documentos `.docx`, generación de hojas de respuesta en PDF y lectura de hojas fotografiadas.
- **Revisión de resultados:** detección de respuestas vacías, múltiples o dudosas y corrección manual de respuestas y calificaciones.
- **Actividades y asistencia:** registro y consulta de actividades, notas y sesiones de asistencia.
- **Importación y exportación:** carga de datos desde Excel y exportación de información académica y reportes.
- **Autenticación y seguridad:** registro, verificación de correo, inicio y cierre de sesión, renovación de tokens y recuperación de contraseña.
- **Auditoría:** registro de operaciones relevantes.

### Funciones para reducir la carga del docente

- **Copiar la planeación de una clase** a otros grupos o al periodo siguiente: configuración de notas, actividades con rúbrica y exámenes con preguntas, con las fechas corridas al nuevo periodo. Repetir la copia no duplica nada.
- **Panel de pendientes:** clases del horario ya dictadas sin asistencia, evaluaciones vencidas con notas incompletas, hojas de examen por revisar y periodos que cierran pronto.
- **Asistencia en un toque:** todo el grupo presente (o igual que la clase anterior) y solo se envían las excepciones.
- **Calificación en lote:** nota para quien no entregó, la misma nota para varios estudiantes o notas pegadas desde Excel (una columna en el orden de la lista, o código y nota).
- **Alertas tempranas:** estudiantes con nota proyectada por debajo de la mínima, inasistencias, entregas vencidas o caída frente al periodo anterior, con umbrales configurables.
- **Análisis de preguntas:** dificultad, discriminación y distractores de cada pregunta, con marcas de posible clave equivocada. Se puede corregir la clave o anular una pregunta y todas las hojas se recalifican.
- **Versiones A-D de un examen:** preguntas y opciones barajadas; las hojas alternan versiones y el QR indica cuál es, así que la calificación sigue siendo automática.
- **Boletín en PDF** por estudiante o de todo el grupo.
- **Borradores de observaciones** del boletín, con plantillas o con IA, y guardado en lote.
- **Preguntas y rúbricas con IA** a partir de un tema o del material de clase.

Las funciones con IA usan Claude (Anthropic) y están apagadas por defecto. A la IA no se le envían nombres, códigos ni documentos de los estudiantes, y lo generado siempre es un borrador que el docente revisa antes de guardar.

## Arquitectura

El backend está organizado como un **monolito modular con arquitectura hexagonal (puertos y adaptadores)**. Cada módulo separa las reglas de negocio de los detalles de infraestructura y de la interfaz HTTP.

```text
com.edusistem.core.<módulo>
├── domain
│   └── Entidades de dominio, objetos de valor, excepciones y puertos
├── application
│   └── Casos de uso y servicios de aplicación
├── infrastructure
│   └── Persistencia, repositorios, mapeadores y adaptadores
└── presentation
    └── Controladores REST y DTOs de entrada/salida
```

Los módulos principales incluyen autenticación, usuarios, autorización, gestión académica, estudiantes, asignaturas, calificaciones, evaluaciones, exámenes, actividades, asistencia, importaciones, exportaciones y auditoría.

El dominio mantiene las reglas de negocio aisladas de Spring, JPA y HTTP. La infraestructura implementa los puertos definidos por el dominio y la aplicación, mientras que la capa de presentación expone los casos de uso mediante endpoints REST.

## Requisitos

- JDK 21
- Maven 3.8 o superior
- PostgreSQL 14 o superior

## Ejecución local

1. Crea una base de datos vacía:

   ```bash
   createdb edusistem
   ```

   También puedes crearla desde tu cliente habitual de PostgreSQL.

2. Copia el archivo de configuración de ejemplo y edita sus valores:

   ```bash
   cp .env.example .env
   ```

3. Configura, como mínimo, las credenciales de PostgreSQL y un secreto JWT de al menos 32 caracteres. Consulta la sección de variables de entorno.

4. Inicia la aplicación desde la raíz del repositorio:

   ```bash
   mvn spring-boot:run
   ```

   Flyway aplica las migraciones de base de datos y Hibernate valida el esquema existente.

Por defecto, la API escucha en `http://localhost:8080`.

### Comprobar el estado de la aplicación

```text
GET http://localhost:8080/actuator/health
```

### Documentación interactiva

Swagger UI y OpenAPI están desactivados por defecto. Para habilitarlos en desarrollo, configura:

```dotenv
API_DOCS_ENABLED=true
```

Después de iniciar la aplicación, abre:

- Swagger UI: `http://localhost:8080/swagger-ui.html`
- Especificación OpenAPI: `http://localhost:8080/v3/api-docs`

No habilites la documentación interactiva en producción salvo que sea necesario y esté protegido según las políticas de despliegue.

## Variables de entorno

La aplicación puede cargar los valores de un archivo `.env` ubicado en la raíz del proyecto. El archivo está excluido de Git; no publiques credenciales ni secretos. En servidores y entornos de integración continua, configura las variables mediante el sistema de despliegue o un gestor de secretos.

| Variable | Uso |
|---|---|
| `DB_URL` | URL JDBC de PostgreSQL. Por defecto: `jdbc:postgresql://localhost:5432/edusistem`. |
| `DB_USERNAME` | Usuario de la base de datos. |
| `DB_PASSWORD` | Contraseña de la base de datos. |
| `JWT_SECRET` | Secreto HMAC de al menos 32 caracteres para firmar los tokens. |
| `JWT_EXPIRATION` | Duración del token de acceso en segundos. Por defecto: `3600`. |
| `JWT_REFRESH_EXPIRATION_DAYS` | Vigencia del token de renovación en días. Por defecto: `30`. |
| `SERVER_PORT` | Puerto HTTP. Por defecto: `8080`. |
| `API_DOCS_ENABLED` | Habilita Swagger UI y OpenAPI. Por defecto: `false`. |
| `CORS_ALLOWED_ORIGINS` | Orígenes permitidos, separados por comas. |
| `STORAGE_PATH` | Directorio para archivos cargados y generados. Por defecto: `./storage`. |
| `STORAGE_ENCRYPTION_KEY` | Clave Base64 para cifrar archivos almacenados. Configúrala en producción y guárdala de forma segura. |
| `MAIL_ENABLED` | Habilita el envío de correos. Por defecto: `false`. |
| `RESEND_API_KEY` | Clave de API de Resend, necesaria si se habilita el correo. |
| `RESEND_FROM` | Dirección remitente configurada en Resend. |
| `SCHOOL_TIMEZONE` | Zona horaria usada para la agenda. Por defecto: `America/Bogota`. |
| `AI_ENABLED` | Habilita el asistente de IA. Por defecto: `false`. |
| `ANTHROPIC_API_KEY` | API key de Anthropic, necesaria si se habilita la IA. |
| `AI_MODEL` | Modelo de Claude. Por defecto: `claude-opus-5-5`. |
| `AI_TIMEOUT` | Tiempo máximo por petición a la IA. Por defecto: `90s`. |
| `FORWARD_HEADERS_STRATEGY` | Estrategia para procesar cabeceras de proxy inverso. Usa `native` cuando corresponda al despliegue. |

Hay otras variables para límites de autenticación, retención de auditoría, versiones de la aplicación y procesamiento de importaciones. Sus valores predeterminados están definidos en la configuración de Spring.

## Pruebas y empaquetado

Ejecuta las pruebas:

```bash
mvn clean test
```

Genera el paquete:

```bash
mvn clean package
```

El JAR generado se encuentra en `target/`. Para ejecutarlo, configura las mismas variables de entorno necesarias para iniciar la aplicación y ejecuta:

```bash
java -jar target/edusistem-backend-0.1.0.jar
```

## Endpoints principales

Los endpoints de la API usan el prefijo `/api/v1`.

| Área | Operaciones principales |
|---|---|
| Autenticación | Registro, verificación de correo, login, renovación y cierre de sesión, perfil, cambio y recuperación de contraseña. |
| Usuarios | Consulta y actualización del perfil propio. |
| Gestión académica | CRUD de grados, grupos, asignaturas y periodos académicos; asignaciones docentes y periodos de enseñanza. |
| Horarios | Gestión de horarios, consulta de clases del día y consulta por rango de fechas. |
| Estudiantes | Listado, consulta y retiro de estudiantes de un grupo. |
| Calificaciones | Escalas de calificación, configuración de ponderaciones y notas del periodo. |
| Evaluaciones | Consulta y actualización de evaluaciones. |
| Exámenes | Creación y administración de exámenes, importación de preguntas y descarga de plantillas. |
| Hojas de respuesta | Generación de PDF, envío de fotografías, consulta de resultados y revisión manual. |
| Actividades y asistencia | Administración de actividades, notas, sesiones y registros de asistencia. |
| Excel | Importación de estudiantes y periodos de enseñanza; exportación de estudiantes, notas, asistencia y reportes completos. |
| Auditoría | Consulta de registros de auditoría. |
| Copia de clases | `POST /teaching-periods/{id}/copy` copia configuración, actividades, rúbricas y exámenes a otras clases. |
| Asistente | `GET /assistant/pending` (pendientes) y `GET /assistant/at-risk` (alertas tempranas). |
| Asistencia rápida | `POST /attendance-sessions/quick` marca a todo el grupo y aplica las excepciones. |
| Calificación en lote | `POST /activities/{id}/grades/bulk` (FILL_MISSING, APPLY_TO_SELECTED, PASTE). |
| Calidad de exámenes | `GET /exams/{id}/item-analysis`, `PUT /exams/{id}/questions/{n}/key` y `POST/GET/DELETE /exams/{id}/versions`. |
| Boletines | `GET /teaching-periods/{id}/students/{studentId}/report-card` y `GET /teaching-periods/{id}/report-cards` (PDF). |
| Borradores | `POST /teaching-periods/{id}/observation-drafts`, `PUT /teaching-periods/{id}/observations`, `POST /exams/question-drafts` y `POST /evaluations/{id}/rubric/draft`. |

Las listas paginadas aceptan `page` y `size`; el tamaño máximo de página es 100. Las respuestas de error usan un formato común con marca de tiempo, código HTTP, código de error, mensaje y ruta.

## Calificación automática de exámenes

El flujo de calificación funciona de la siguiente manera:

1. El backend genera una hoja de respuestas en PDF con marcadores de referencia, un código QR y las burbujas correspondientes a las preguntas.
2. El QR identifica el examen y al estudiante mediante códigos internos; el backend valida esos datos antes de procesar la hoja.
3. Al recibir la fotografía, el procesador detecta los marcadores, corrige la perspectiva y analiza el relleno de las burbujas.
4. Cada respuesta se clasifica como marcada, vacía, con selección múltiple o pendiente de revisión cuando la lectura no es suficientemente clara.
5. El sistema calcula la puntuación del examen y la convierte a la escala de calificación configurada.
6. El docente puede revisar y corregir respuestas o la nota final. Las operaciones relevantes quedan registradas en la auditoría.

La lectura automática depende de la calidad de la imagen y de los umbrales de detección configurados en `application.yml` bajo `edusistem.omr`.

Si el examen tiene versiones, el QR (`EDU2|examen|versión|código`) indica la versión de la hoja y cada respuesta se traduce a la numeración y las letras del examen original. Así, la revisión, la nota y el análisis de preguntas siempre trabajan sobre el original. Las hojas `EDU1` de un examen que después recibió versiones se leen como versión A, que conserva el orden original.

## Importación de preguntas desde Word

Los exámenes pueden importar preguntas desde archivos `.docx`. El documento debe incluir el enunciado, las opciones y la respuesta correcta. El puntaje por pregunta es opcional.

Ejemplo:

```text
1. ¿Cuál es la capital de Colombia?
A) Medellín
B) Bogotá
C) Cali
D) Cartagena
Respuesta: B
Puntos: 2
```

La plantilla se puede obtener desde `GET /api/v1/exams/import/template`. Si el documento contiene errores de formato o validación, la API devuelve los errores encontrados para que puedan corregirse.

## Base de datos

Flyway administra las migraciones en `src/main/resources/db/migration`. El esquema se actualiza al iniciar la aplicación; Hibernate valida la estructura y no se encarga de crearla automáticamente.

---

EduSistem es un proyecto de desarrollo de software orientado a la gestión académica y la automatización de procesos docentes.
