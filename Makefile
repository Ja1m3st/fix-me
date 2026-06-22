ROUTER_CLASS = com.fortytwo.RouterApplication
MARKET_CLASS = com.fortytwo.MarketApplication
BROKER_CLASS = com.fortytwo.BrokerApplication

all: compile

compile:
	mvn install -DskipTests

run-router:
	mvn exec:java -pl router -Dexec.mainClass="$(ROUTER_CLASS)"

run-broker:
	mvn exec:java -pl broker -Dexec.mainClass="$(BROKER_CLASS)"

run-market:
	mvn exec:java -pl market -Dexec.mainClass="$(MARKET_CLASS)"

clean:
	mvn clean

re: clean all

.PHONY: all compile run-router run-broker run-market clean re