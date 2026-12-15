FROM eclipse-temurin:11-jre-jammy

WORKDIR /app

COPY *.jar app.jar

ENV JAVA_TOOL_OPTIONS=""

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
