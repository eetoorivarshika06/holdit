FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /workspace
COPY backend/pom.xml ./pom.xml
COPY backend/.mvn ./.mvn
COPY backend/mvnw ./mvnw
COPY backend/src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre-alpine AS runtime

WORKDIR /app
RUN addgroup -S holdit && adduser -S holdit -G holdit
COPY --from=build --chown=holdit:holdit /workspace/target/*.jar /app/app.jar
USER holdit
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
