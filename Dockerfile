FROM eclipse-temurin:25-jre-noble
COPY build/libs/app.jar /app.jar
ENTRYPOINT ["java", "-Xms384m", "-Xmx384m", "-jar", "/app.jar"]
