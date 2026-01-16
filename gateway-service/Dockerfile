# =============================================================================
# Multi-stage build — gateway-service
# =============================================================================

# Stage 1: build
FROM eclipse-temurin:25-jdk-alpine AS builder
WORKDIR /build

COPY pom.xml .
COPY src ./src

RUN apk add --no-cache maven && \
    mvn -q -DskipTests package

# Stage 2: runtime
FROM eclipse-temurin:25-jre-alpine
WORKDIR /app

RUN addgroup -S nexus && adduser -S nexus -G nexus

COPY --from=builder /build/target/*.jar app.jar
RUN chown nexus:nexus app.jar

USER nexus

EXPOSE 8080

ENTRYPOINT ["java", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-jar", "app.jar"]
# non-root user applied
# security hardening
