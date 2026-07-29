# ─── Stage 1: Build ───────────────────────────────────────────────────────────
FROM amazoncorretto:21 AS builder

WORKDIR /build

# Install tools required by Maven wrapper
RUN yum install -y tar gzip which && yum clean all

# Copy Maven wrapper and pom first to allow Docker layer caching
COPY pom.xml .
COPY .mvn/ .mvn/
COPY mvnw .

# Fix execute permission
RUN chmod +x mvnw

# Download dependencies
RUN ./mvnw dependency:go-offline -B

# Copy source and build
COPY src/ src/
RUN ./mvnw clean package -DskipTests -B

# Extract Spring Boot layered JAR
RUN mkdir -p /build/extracted && \
    java -Djarmode=layertools -jar /build/target/edge-api-*.jar extract --destination /build/extracted


# ─── Stage 2: Runtime ─────────────────────────────────────────────────────────
FROM amazoncorretto:21

WORKDIR /app

# Install shadow-utils to create non-root user
RUN yum install -y shadow-utils && \
    useradd -r -u 1001 -g root edgeapi && \
    yum clean all

# Copy extracted Spring Boot layers from builder stage
COPY --from=builder /build/extracted/dependencies/ ./
COPY --from=builder /build/extracted/spring-boot-loader/ ./
COPY --from=builder /build/extracted/snapshot-dependencies/ ./
COPY --from=builder /build/extracted/application/ ./

# Copy QA environment file into image
COPY .env.qa /app/.env.qa

# Create base app directory for file uploads and set ownership
RUN mkdir -p /opt/edge-app/uploads && \
    chown -R edgeapi:root /app /opt/edge-app

# Switch to non-root user
USER edgeapi

# Expose internal API port
EXPOSE 8080

# JVM tuning for containers
ENV JAVA_OPTS="-XX:+UseContainerSupport \
               -XX:MaxRAMPercentage=75.0 \
               -XX:+ExitOnOutOfMemoryError \
               -Djava.security.egd=file:/dev/./urandom"

ENTRYPOINT ["sh", "-c", "set -a && . /app/.env.qa && set +a && java $JAVA_OPTS org.springframework.boot.loader.launch.JarLauncher"]