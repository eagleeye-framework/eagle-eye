FROM eclipse-temurin:27.0.1.1_4-jdk-resolute AS build
RUN apt-get update && apt-get install -y --no-install-recommends libatomic1 && rm -rf /var/lib/apt/lists/*
WORKDIR /workspace
COPY pom.xml ./
COPY .mvn/ .mvn/
COPY --chmod=0755 mvnw ./mvnw
COPY docs/schemas/ ./docs/schemas/
COPY docs/*-raw-reports-*.asyncapi.yaml ./docs/
COPY docs/examples/collector-raw-report.json ./docs/examples/
COPY docs/research/poland-event-location-rules.json docs/research/italy-event-location-rules.json ./docs/research/
COPY tools/model-generation/package*.json tools/model-generation/generate-models.cjs ./tools/model-generation/
COPY src/ src/
COPY tests-integration/ tests-integration/
RUN ./mvnw -B -ntp verify

FROM eclipse-temurin:27.0.1.1_4-jre-resolute
WORKDIR /app
COPY --from=build --chown=10001:10001 /workspace/target/eagle-eye-*.jar ./eagle-eye.jar
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/eagle-eye.jar"]
