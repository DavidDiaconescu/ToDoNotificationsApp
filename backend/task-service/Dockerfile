# syntax=docker/dockerfile:1
# ---- build stage: Maven + JDK 17 ----
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -q -B dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -DskipTests package && cp target/*.jar /app.jar

# ---- runtime stage: JRE 17 ----
FROM eclipse-temurin:17-jre
RUN useradd --system --uid 1001 spring
USER spring
WORKDIR /app
COPY --from=build /app.jar app.jar
EXPOSE 8081
ENV JAVA_OPTS=""
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
