FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
COPY pom.xml .
COPY src src
# Tests need Docker, so they run in CI (mvn verify) before this image is built.
RUN mvn -B -ntp -DskipTests package

FROM eclipse-temurin:25-jre
# curl is for the ECS container health check.
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*
COPY --from=build /src/target/app.jar /app.jar
USER nobody
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app.jar"]
