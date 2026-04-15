# ── Stage 1: Build ──────────────────────────────────────────────────────────
FROM eclipse-temurin:17-jdk-alpine AS builder
WORKDIR /build

# Copy parent POM
COPY pom.xml .
COPY auth-service/pom.xml auth-service/pom.xml
COPY auth-service/src     auth-service/src

RUN apk add --no-cache maven 2>/dev/null; \
    mvn -f auth-service/pom.xml package -DskipTests -q \
        -Dmaven.repo.local=/root/.m2

# ── Stage 2: Runtime ─────────────────────────────────────────────────────────
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

RUN addgroup -S bfsi && adduser -S bfsi -G bfsi
USER bfsi

COPY --from=builder /build/auth-service/target/*.jar app.jar

HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
  CMD wget -qO- http://localhost:8081/actuator/health || exit 1

EXPOSE 8081

ENTRYPOINT ["java", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-XX:+UseG1GC", \
  "-XX:+ExitOnOutOfMemoryError", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-jar", "app.jar"]
