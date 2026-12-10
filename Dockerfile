# ---------- BUILD STAGE ----------
FROM maven:3.9.6-eclipse-temurin-17 AS builder

WORKDIR /app
COPY . .

# Librerías: primero el espejo de Google y, si falta algo, Maven Central (ver docker/maven-settings.xml)
RUN mvn -s docker/maven-settings.xml clean package -DskipTests

# ---------- RUNTIME STAGE ----------
# Solo el JRE (no el JDK completo): imagen más chica, se descarga y arranca más rápido
FROM eclipse-temurin:17-jre

WORKDIR /app

# copiar el jar generado
COPY --from=builder /app/target/*.jar app.jar

EXPOSE 8080

# Ajustes para una máquina chica (1 CPU, 1 GB):
# - SerialGC: el recolector de memoria más liviano, el indicado con un solo procesador
# - MaxRAMPercentage: usa hasta el 75 % de la memoria de la máquina para los datos
# - Xshare: usa las clases de Java ya preparadas que trae la imagen (arranque más rápido)
CMD ["java", "-XX:+UseSerialGC", "-XX:MaxRAMPercentage=75", "-Xshare:auto", "-jar", "app.jar"]
