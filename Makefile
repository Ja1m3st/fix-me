ROUTER_JAR = router/target/router-1.0-SNAPSHOT-jar-with-dependencies.jar
MARKET_JAR = market/target/market-1.0-SNAPSHOT-jar-with-dependencies.jar
BROKER_JAR = broker/target/broker-1.0-SNAPSHOT-jar-with-dependencies.jar

all: package

package:
	mvn clean package -DskipTests

run-router:
	java -jar $(ROUTER_JAR)

run-broker:
	java -jar $(BROKER_JAR)

run-market:
	java -jar $(MARKET_JAR)

clean:
	mvn clean

re: clean all

.PHONY: all package run-router run-broker run-market clean re