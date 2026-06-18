ROUTER_CLASS = com.fortytwo.RouterApplication
MARKET_CLASS = com.fortytwo.MarketApplication
BROKER_CLASS = com.fortytwo.BrokerApplication

all: compile

compile:
	mvn compile

run-router:
	@java -cp router/target/classes:core/target/classes $(ROUTER_CLASS)

run-broker:
	@java -cp broker/target/classes:core/target/classes $(BROKER_CLASS)

run-market:
	@java -cp market/target/classes:core/target/classes $(MARKET_CLASS)

clean:
	mvn clean

re: clean all

.PHONY: all compile run clean re