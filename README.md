# LHM Treatment Course (UC-01)

Applied Software Engineering (CP6UA19O), Assignment 2.
Java 17 command line program with JUnit 5 tests. Source is in `src/lhm`, tests in `test/lhm`.

## Run
    javac --release 17 -d out src/lhm/*.java
    java -cp out lhm.Main

## Test
Put `junit-platform-console-standalone-1.10.2.jar` in the project folder, then:

    javac --release 17 -d out -cp junit-platform-console-standalone-1.10.2.jar src/lhm/*.java test/lhm/*.java
    java -jar junit-platform-console-standalone-1.10.2.jar execute --class-path out --select-class lhm.LHMSystemTest
