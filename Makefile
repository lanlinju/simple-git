
run:
	java -DLogLevel=DEBUG git.Main $(filter-out $@,$(MAKECMDGOALS))

build:
	python build.py
