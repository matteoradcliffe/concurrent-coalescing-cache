# Makefile for Cache Solution

JAVAC = javac
JAVA = java
JAR = jar
SRC_DIR = src/main/java
BUILD_DIR = build
PACKAGE = edu/wm/csci/os/cache
FRAMEWORK_JAR = ../framework/build/cache-framework.jar

SOURCES = $(SRC_DIR)/$(PACKAGE)/CoalescingCache.java \
          $(SRC_DIR)/$(PACKAGE)/Driver.java

CLASSES = $(BUILD_DIR)/$(PACKAGE)/CoalescingCache.class \
          $(BUILD_DIR)/$(PACKAGE)/Driver.class

all: $(BUILD_DIR)/cache-solution.jar

$(BUILD_DIR)/cache-solution.jar: $(CLASSES)
	cd $(BUILD_DIR) && $(JAR) cf cache-solution.jar $(PACKAGE)/*.class

$(BUILD_DIR)/$(PACKAGE)/%.class: $(SRC_DIR)/$(PACKAGE)/%.java
	@mkdir -p $(BUILD_DIR)/$(PACKAGE)
	$(JAVAC) -cp $(FRAMEWORK_JAR) -d $(BUILD_DIR) -sourcepath $(SRC_DIR) $<

run: all
	$(JAVA) -cp $(BUILD_DIR):$(FRAMEWORK_JAR) edu.wm.csci.os.cache.Driver

clean:
	rm -rf $(BUILD_DIR)

.PHONY: all run clean
