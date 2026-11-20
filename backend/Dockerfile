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
# All settings come from environment variables (DB_URL, DB_USER, DB_PASSWORD, GITHUB_*, GEMINI_*, ...)
ENTRYPOINT ["java", "-jar", "app.jar"]
