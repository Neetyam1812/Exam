# ---- Build stage ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

# Copy Maven wrapper and pom first for layer caching
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -B -DskipTests dependency:go-offline

# Copy application source and build the Spring Boot jar
COPY src src
RUN ./mvnw -B -DskipTests clean package && cp target/*.jar /app/app.jar

# ---- Runtime stage ----
FROM eclipse-temurin:21-jre
WORKDIR /app

# Install fonts required by PDFBox and OpenPDF on Linux
RUN apt-get update \
    && apt-get install -y --no-install-recommends fontconfig fonts-dejavu-core \
    && rm -rf /var/lib/apt/lists/*

# Create non-root user and writable upload directory
RUN groupadd --system appuser \
    && useradd --system --gid appuser --home-dir /app appuser \
    && mkdir -p /app/uploads \
    && chown -R appuser:appuser /app

COPY --from=build --chown=appuser:appuser /app/app.jar /app/app.jar
COPY --chown=appuser:appuser docker-entrypoint.sh /app/docker-entrypoint.sh
RUN sed -i 's/\r$//' /app/docker-entrypoint.sh && chmod +x /app/docker-entrypoint.sh

USER appuser

ENV PORT=8081 \
    UPLOAD_DIR=/app/uploads \
    THYMELEAF_CACHE=true \
    JPA_SHOW_SQL=false \
    JPA_DDL_AUTO=update \
    JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0"

EXPOSE 8081

ENTRYPOINT ["/app/docker-entrypoint.sh"]
