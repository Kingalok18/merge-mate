# Backend image (e.g. for Render). Build: docker build -t mergemate-backend ./backend
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/mergemate-1.0.0.jar app.jar
EXPOSE 8080
# Fit in a 512 MB free instance; override with the JAVA_TOOL_OPTIONS env var if you have more memory
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1"
# All settings come from environment variables (DB_URL, DB_USER, DB_PASSWORD, GITHUB_*, GEMINI_*, ...)
ENTRYPOINT ["java", "-jar", "app.jar"]
