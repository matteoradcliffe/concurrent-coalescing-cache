# Makefile for Cache Framework

JAVAC = javac
JAR = jar
SRC_DIR = src/main/java
BUILD_DIR = build
PACKAGE = edu/wm/csci/os/cache

# Driver.java is a template for students to modify, not included in JAR
SOURCES = $(SRC_DIR)/$(PACKAGE)/Cache.java \
          $(SRC_DIR)/$(PACKAGE)/FetchService.java \
          $(SRC_DIR)/$(PACKAGE)/Driver.java

JAR_SOURCES = $(SRC_DIR)/$(PACKAGE)/Cache.java \
              $(SRC_DIR)/$(PACKAGE)/FetchService.java

CLASSES = $(BUILD_DIR)/$(PACKAGE)/Cache.class \
          $(BUILD_DIR)/$(PACKAGE)/FetchService.class

JAR_CLASSES = $(BUILD_DIR)/$(PACKAGE)/Cache.class \
              $(BUILD_DIR)/$(PACKAGE)/FetchService.class

all: $(BUILD_DIR)/cache-framework.jar

# Compile all classes including Driver for reference
compile: $(CLASSES)

# Create JAR with only interfaces (Driver.java is a template, not in JAR)
$(BUILD_DIR)/cache-framework.jar: $(JAR_CLASSES)
	cd $(BUILD_DIR) && $(JAR) cf cache-framework.jar $(PACKAGE)/Cache.class $(PACKAGE)/FetchService.class

$(BUILD_DIR)/$(PACKAGE)/%.class: $(SRC_DIR)/$(PACKAGE)/%.java
	@mkdir -p $(BUILD_DIR)/$(PACKAGE)
	$(JAVAC) -d $(BUILD_DIR) -sourcepath $(SRC_DIR) $<

clean:
	rm -rf $(BUILD_DIR)

.PHONY: all clean
