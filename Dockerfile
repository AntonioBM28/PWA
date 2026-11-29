# ===== Etapa 1: compilacion =====
FROM eclipse-temurin:17-jdk-alpine AS builder
WORKDIR /app

# Primero solo Gradle y la definicion del proyecto: si no cambian, Docker reutiliza la capa
# con las dependencias descargadas y las siguientes compilaciones son mas rapidas.
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew --no-daemon dependencies > /dev/null

# Despues el codigo fuente. Las pruebas se corren antes de subir los cambios, no en el despliegue.
COPY src ./src
RUN ./gradlew --no-daemon bootJar -x test

# ===== Etapa 2: ejecucion =====
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

# La aplicacion no corre como root
RUN addgroup -S app && adduser -S app -G app
COPY --from=builder /app/build/libs/prueba-1.0.jar app.jar
USER app

# Render asigna el puerto en la variable PORT (application.properties: server.port=${PORT:8080})
EXPOSE 8080

# Memoria relativa al contenedor (el plan gratuito de Render tiene 512 MB) y ajustes para
# arrancar mas rapido con poca CPU. Se pueden cambiar con la variable JAVA_OPTS en Render.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
