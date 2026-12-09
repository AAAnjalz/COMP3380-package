# Winnipeg Transit Analytics

COMP 3380 Group Project

A Java command-line application for analyzing Winnipeg Transit data using Microsoft SQL Server.

## Requirements

- Java 11+ (Maven is bundled in `./apache-maven-3.9.16`)
- Access to Uranium SQL Server (`auth.cfg`)
- University VPN if off campus

## Reset and Populate the Database

1. Drop all existing transit tables in `pulokhma` and create the fresh 9-table schema (`schema.sql`):

   ```bash
   ./apache-maven-3.9.16/bin/mvn compile exec:java -Dexec.mainClass=ca.umanitoba.transit.ImportMain "-Dexec.args=--reset"
   ```

2. Populate all nine tables from `data/` (if interrupted over VPN, re-run the same command to resume):

   ```bash
   ./apache-maven-3.9.16/bin/mvn compile exec:java -Dexec.mainClass=ca.umanitoba.transit.ImportMain "-Dexec.args=--load data"
   ```

## How to Run

1. Open the terminal in the project directory containing `pom.xml`.

2. Compile and run the interactive query program:

   ```bash
   ./apache-maven-3.9.16/bin/mvn compile exec:java -Dexec.mainClass=ca.umanitoba.transit.Main
   ```

3. Select a query from 1–13 and follow the instructions.

4. Enter `0` to exit the program.
