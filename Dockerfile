FROM eclipse-temurin:21-jre-noble
WORKDIR /app
COPY build/libs/stockflow-0.0.1-SNAPSHOT.jar app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]