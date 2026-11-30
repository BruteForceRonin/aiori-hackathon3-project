FROM eclipse-temurin:21-jdk AS build
WORKDIR /build
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
RUN sed -i 's/\r$//' mvnw && sh mvnw -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/target/adapter-a-spring-*.jar /app/app.jar
USER 10001
ENTRYPOINT ["java", "-Xmx512m", "-jar", "/app/app.jar"]
