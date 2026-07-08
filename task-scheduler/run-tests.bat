@echo off
cd /d %~dp0
javac -cp lib\junit-standalone.jar *.java
java -cp .;lib\junit-standalone.jar ^
  org.junit.platform.console.ConsoleLauncher ^
  --scan-classpath ^
  --include-classname=.*Test