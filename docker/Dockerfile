# Перед сборкой образа нужен WAR: ./gradlew war
FROM quay.io/wildfly/wildfly:40.0.1.Final-jdk17

ARG PG_JDBC_VERSION=42.7.13
ADD --chown=jboss:jboss https://repo1.maven.org/maven2/org/postgresql/postgresql/${PG_JDBC_VERSION}/postgresql-${PG_JDBC_VERSION}.jar /tmp/postgresql.jar
COPY --chown=jboss:jboss docker/wildfly-datasource.cli /tmp/wildfly-datasource.cli

RUN /opt/jboss/wildfly/bin/jboss-cli.sh --file=/tmp/wildfly-datasource.cli \
    && rm -rf /tmp/wildfly-datasource.cli /tmp/postgresql.jar \
        /opt/jboss/wildfly/standalone/configuration/standalone_xml_history \
        /opt/jboss/wildfly/standalone/data /opt/jboss/wildfly/standalone/log /opt/jboss/wildfly/standalone/tmp

COPY --chown=jboss:jboss build/libs/islab.war /opt/jboss/wildfly/standalone/deployments/islab.war
