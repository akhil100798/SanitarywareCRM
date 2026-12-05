FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace

COPY pom.xml ./
RUN set -eu; \
    for attempt in 1 2 3 4; do \
        if mvn -B -ntp dependency:go-offline; then \
            exit 0; \
        fi; \
        if [ "$attempt" -eq 4 ]; then \
            echo "Maven dependency prefetch failed after $attempt attempts." >&2; \
            exit 1; \
        fi; \
        delay=$((attempt * 15)); \
        echo "Maven Central request failed; retrying dependency prefetch in ${delay}s (attempt $((attempt + 1))/4)." >&2; \
        sleep "$delay"; \
    done

COPY src ./src
RUN set -eu; \
    for attempt in 1 2 3 4; do \
        if mvn -B -ntp -DskipTests package; then \
            exit 0; \
        fi; \
        if [ "$attempt" -eq 4 ]; then \
            echo "Maven package build failed after $attempt attempts." >&2; \
            exit 1; \
        fi; \
        delay=$((attempt * 15)); \
        echo "Maven package build failed; retrying in ${delay}s (attempt $((attempt + 1))/4)." >&2; \
        sleep "$delay"; \
    done

FROM eclipse-temurin:17-jre-jammy AS runtime
RUN apt-get update \
    && apt-get install --no-install-recommends -y curl tesseract-ocr tesseract-ocr-eng \
    && rm -rf /var/lib/apt/lists/*

RUN groupadd --system crm \
    && useradd --system --gid crm --home-dir /app crm

WORKDIR /app
RUN mkdir -p /app/uploads \
    && chown -R crm:crm /app \
    && chmod 755 /app/uploads

COPY --from=build --chown=crm:crm /workspace/target/*.jar app.jar

VOLUME ["/app/uploads"]
USER crm
ENV SPRING_PROFILES_ACTIVE=prod \
    SERVER_PORT=8081

EXPOSE 8081
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
    CMD curl --fail --silent http://localhost:8081/api/health || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
