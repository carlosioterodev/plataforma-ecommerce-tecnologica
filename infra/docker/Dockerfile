# PagaYa API sobre PostgreSQL · imagen para Docker
FROM eclipse-temurin:8-jre

WORKDIR /opt/pagaya

# Jar, drivers JDBC, Billetera web y configuración
COPY pagaya-api.jar .
COPY lib/ lib/
COPY web/ web/
COPY pagaya.properties .

EXPOSE 8090

CMD ["java", "-jar", "pagaya-api.jar"]
