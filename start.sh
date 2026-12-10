#!/bin/bash
set -euo pipefail

if [ -n "${JAR_PATH:-}" ] && [ -f "$JAR_PATH" ]; then
    FOUND_JAR="$JAR_PATH"
else
    FOUND_JAR=$(find . -maxdepth 3 -name "*.jar" ! -name "*-plain.jar" | head -n 1)
fi

if [ -z "${FOUND_JAR:-}" ]; then
    echo "Error: Could not find executable Spring Boot .jar file."
    exit 1
fi

strip_quotes() {
    local val="${1:-}"
    val="${val%\"}"
    val="${val#\"}"
    echo "$val"
}

export DB_URL=$(strip_quotes "${DB_URL:-${RENDER_DB_URL:-}}")
export DB_USER=$(strip_quotes "${DB_USER:-${RENDER_DB_USER:-}}")
export DB_PASSWORD=$(strip_quotes "${DB_PASSWORD:-${RENDER_DB_PASSWORD:-}}")
export JWT_SECRET=$(strip_quotes "${JWT_SECRET:-}")
export DATA_ENCRYPTION_KEY=$(strip_quotes "${DATA_ENCRYPTION_KEY:-}")
export CORS_ALLOWED_ORIGINS=$(strip_quotes "${CORS_ALLOWED_ORIGINS:-}")

if [ -n "$DB_URL" ]; then
    if [[ "$DB_URL" == postgres://* ]]; then
        DB_URL="jdbc:postgresql://${DB_URL#postgres://}"
    elif [[ "$DB_URL" == postgresql://* ]]; then
        DB_URL="jdbc:postgresql://${DB_URL#postgresql://}"
    elif [[ "$DB_URL" != jdbc:* ]]; then
        DB_URL="jdbc:postgresql://${DB_URL}"
    fi
    export DB_URL
fi

echo "Starting hardened standalone backend from $FOUND_JAR (JVM bytecode verification enabled)..."
# AUD-016: -Xverify:none intentionally removed to enforce full JVM bytecode verification
exec java -XX:MaxRAMPercentage=75.0 -XX:+UseG1GC -Djava.security.egd=file:/dev/./urandom -jar "$FOUND_JAR"
