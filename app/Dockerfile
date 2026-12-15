FROM eclipse-temurin:21-jre
WORKDIR /app
COPY build/libs/dealrush.jar app.jar
# 컨테이너 메모리 한도(1GB)의 60%를 힙으로 사용
ENV JAVA_OPTS="-XX:MaxRAMPercentage=60 -XX:+UseG1GC"
EXPOSE 8080 8081
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
