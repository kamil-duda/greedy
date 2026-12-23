# The Spark image of the local stack: the PostgreSQL JDBC driver is on the classpath of every process (Connect driver
# and executors), so no job resolves --packages at start-up. Plain ADD + sha256sum, no BuildKit-only syntax: the
# Testcontainers builder is the classic one.
FROM apache/spark:4.3.0-scala2.13-java21-ubuntu

USER root
ADD https://repo1.maven.org/maven2/org/postgresql/postgresql/42.7.15/postgresql-42.7.15.jar /opt/spark/jars/
RUN echo "9776fca62dfc84f312d5c1aff9791f6f3cf56d518a8eca4a3a8dca7a95ef8881  /opt/spark/jars/postgresql-42.7.15.jar" \
		| sha256sum -c - \
	&& chown spark:spark /opt/spark/jars/postgresql-42.7.15.jar \
	&& chmod 644 /opt/spark/jars/postgresql-42.7.15.jar
# The Spark processes read both from here
COPY spark-defaults.conf log4j2.properties /opt/spark/conf/
USER spark
