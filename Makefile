
JAR_PATH := $(CURDIR)/gitlet.jar

gitlet:
	java -DLogLevel=DEBUG -Duser.dir=$(CURDIR)/test-repo -jar $(JAR_PATH) $(filter-out $@,$(MAKECMDGOALS))

# 防止 make 将参数当作目标
%:
	@:

build:
	python build.py


