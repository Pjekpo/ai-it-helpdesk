# Builds the ticket API into a small image. Run from the repo root: docker build -t helpdesk-api ticket-api
FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -q -B dependency:go-offline
COPY src/ src/
RUN ./mvnw -q -B -DskipTests package && cp target/ticket-api.jar /ticket-api.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 helpdesk
USER 10001
COPY --from=build /ticket-api.jar /app/ticket-api.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/ticket-api.jar"]
