# Stage 1: Build JAR and copy runtime dependencies
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app

COPY pom.xml .
COPY src ./src

RUN mvn -B -DskipTests package dependency:copy-dependencies -DoutputDirectory=target/dependency

# Stage 2: Lightweight Java 17 runtime with PyTorch native support
FROM eclipse-temurin:17-jre
WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends libgomp1 \
    && rm -rf /var/lib/apt/lists/*

COPY --from=build /app/target/waste-classifier-1.0-SNAPSHOT.jar /app/app.jar
COPY --from=build /app/target/dependency /app/libs
COPY models /app/models
COPY test.jpg /app/test.jpg

ENV PORT=7860
EXPOSE 7860

CMD ["java", "-Xmx2g", "-cp", "app.jar:libs/*", "com.wasteclassifier.WebApp"]
