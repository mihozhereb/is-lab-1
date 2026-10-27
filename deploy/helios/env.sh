export JAVA_HOME=/usr/local/openjdk17
export PATH=$JAVA_HOME/bin:$PATH
export JDK_JAVA_OPTIONS="-Xmx512m -XX:MaxMetaspaceSize=256m -Dfile.encoding=UTF-8"
export DB_PASSWORD="$(cut -d: -f5 ~/.pgpass | head -1)"
export WF=$HOME/islab/wildfly-40.0.1.Final
