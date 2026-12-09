# Winnipeg Transit Analytics

COMP 3380 Group Project

A Java command-line application for analyzing Winnipeg Transit data using Microsoft SQL Server.

## Requirements

- Java 11+ (Maven is bundled in `./apache-maven-3.9.16`)
- Access to Uranium SQL Server (`auth.cfg`)

## Getting Started

```bash
git clone https://github.com/AAAnjalz/COMP3380-package.git
cd COMP3380-package
```

Run all commands from this folder.

## Load the Database

Skip this if the tables are already loaded.

1. Drop any existing tables and create the schema:

   ```bash
   ./apache-maven-3.9.16/bin/mvn -q compile exec:java -Dexec.mainClass=ca.umanitoba.transit.ImportMain "-Dexec.args=--reset"
   ```

2. Load all data from `data/` (takes a while, re-run to resume if interrupted):

   ```bash
   ./apache-maven-3.9.16/bin/mvn -q compile exec:java -Dexec.mainClass=ca.umanitoba.transit.ImportMain "-Dexec.args=--load data"
   ```

> `data/stop_event.csv` is stored with Git LFS, so loading needs `git lfs` installed before cloning. Running the queries does not.

## Run the Program

```bash
./apache-maven-3.9.16/bin/mvn -q compile exec:java -Dexec.mainClass=ca.umanitoba.transit.Main
```

Select a query from 1–13 and follow the prompts. Enter `0` to exit.
