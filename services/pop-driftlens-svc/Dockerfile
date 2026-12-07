FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:25-jre
WORKDIR /app
RUN mkdir /app/raw /app/security && chown -R 10001:10001 /app
COPY --from=build /build/target/app.jar /app/service.jar
USER 10001:10001
EXPOSE 8080
ENV RAW_DIRECTORY=/app/raw
ENV AUTH_DIRECTORY=/app/security/identity
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "/app/service.jar"]
