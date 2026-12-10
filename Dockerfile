# Stage 1: Build the application
FROM gradle:8.10-jdk21 AS builder
WORKDIR /app

COPY build.gradle settings.gradle ./
COPY gradle gradle
COPY gradlew ./
RUN chmod +x gradlew
RUN ./gradlew dependencies --no-daemon

COPY src src
COPY Document_Templates Document_Templates
RUN ./gradlew bootJar --no-daemon

# Stage 2: Hardened non-root runtime image (AUD-016)
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN apk add --no-cache bash curl \
    && addgroup -g 1001 -S appgroup \
    && adduser -u 1001 -S appuser -G appgroup \
    && mkdir -p /app/local-storage /app/Document_Templates \
    && chown -R appuser:appgroup /app

COPY --from=builder --chown=appuser:appgroup /app/build/libs/*.jar app.jar
COPY --chown=appuser:appgroup Document_Templates /app/Document_Templates
COPY --chown=appuser:appgroup start.sh /app/start.sh
RUN chmod 550 /app/start.sh

USER 1001:1001

ENV JAR_PATH="/app/app.jar"
ENV SPRING_PROFILES_ACTIVE="prod"
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
    CMD curl -fsS http://localhost:${PORT:-8080}/health || exit 1

CMD ["bash", "/app/start.sh"]
