# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app
ENTRYPOINT ["java", "-Xms64m", "-Xmx256m", "-jar", "/app/service.jar"]

FROM runtime AS discovery-server
COPY --from=build /src/discovery-server/target/discovery-server-*.jar /app/service.jar

FROM runtime AS identity-service
COPY --from=build /src/identity-service/target/identity-service-*.jar /app/service.jar

FROM runtime AS inventory-service
COPY --from=build /src/inventory-service/target/inventory-service-*.jar /app/service.jar

FROM runtime AS machine-coldchain-service
COPY --from=build /src/machine-coldchain-service/target/machine-coldchain-service-*.jar /app/service.jar

FROM runtime AS api-gateway
COPY --from=build /src/api-gateway/target/api-gateway-*.jar /app/service.jar
