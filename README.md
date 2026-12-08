# Winnipeg Transit Analytics

COMP 3380 Java command-line application for SQL Server. It combines four datasets: Winnipeg Transit performance, pass-ups, ECCC hourly weather and the [Winnipeg Transit GTFS schedule](https://gtfs.winnipegtransit.com/google_transit.zip). The nine cleaned CSVs in `data/` describe November 3–22, 2026; no live feed is required to run the program. See [migration notes and counts](tools/GTFS_MIGRATION.md) and [input/output hashes](tools/gtfs_migration_report.json).

## Check the project locally (no database)

Use Java 11+ and Git LFS for the large event file. From the directory containing `pom.xml`, use the bundled Linux/WSL Maven launcher (or replace it with `mvn` if Maven is installed):

```sh
./apache-maven-3.9.16/bin/mvn package
./apache-maven-3.9.16/bin/mvn compile org.codehaus.mojo:exec-maven-plugin:3.6.2:java \
  -Dexec.mainClass=ca.umanitoba.transit.ImportMain '-Dexec.args=--validate data'
```

`--validate` checks all nine CSV headers. The separate [Python migration and tests](tools/GTFS_MIGRATION.md) check row counts, keys and schedule coverage. To regenerate the CSVs you need the frozen pre-GTFS export **and** the pinned [raw schedule ZIP](sources/winnipeg-transit-gtfs-2026-12-08.zip), not a fresh download from the rolling feed URL. Raw schedule SHA-256: `7764fbe27404290366ca340ffcd4b3be4fb57511968e899f522537ad32947789`. In another checkout the old export corresponds to the eight `data/*.csv` files in this package at commit `7c9adf3c5f46309fa64ae21340f910a97ecffd5a` with LFS objects materialized. Supply that directory via `--legacy` if necessary. **Before sharing via Git:** configure Git LFS for the Git installation that will stage `data/stop_event.csv`; confirm `git lfs ls-files` recognizes the file. The working CSV is about 212 MB and must not be committed as a normal Git blob or submitted as a pointer-only CSV.

## Install and load a fresh SQL Server target

The nine-table schema is **not compatible with the previous eight-table database**. Do not overwrite a working class demo. Use an authorized fresh test database with a `pulokhma` schema first. Apply `schema.sql` there using a SQL Server client that supports `GO`. The script refuses to replace existing transit objects. Obtain permission and arrange a backup and cutover before moving a shared environment to this version.

Set `TRANSIT_JDBC_URL` (SQL Server JDBC URL for that host), `TRANSIT_DB_NAME`, `TRANSIT_DB_USER` and `TRANSIT_DB_PASSWORD` in your local environment, not in a committed file or screenshot. Run:

```sh
./apache-maven-3.9.16/bin/mvn compile org.codehaus.mojo:exec-maven-plugin:3.6.2:java \
  -Dexec.mainClass=ca.umanitoba.transit.ImportMain '-Dexec.args=--load data'
```

The importer checks headers and all target tables before the first insert, then loads in foreign-key order. A table that is not empty stops a new load. Commits are per table: if an import fails partway through, inspect the error and use a fresh target for a full retry. It does not reset populated tables.

## Run the analyst interface

```sh
./apache-maven-3.9.16/bin/mvn compile org.codehaus.mojo:exec-maven-plugin:3.6.2:java \
  -Dexec.mainClass=ca.umanitoba.transit.Main
```

Keep the same four environment variables set to query the same test database. Without them, the original interface configuration uses `auth.cfg` and Uranium (use the university VPN off campus); this requires the **new schema to have been deployed there**. Choose queries `1`–`13` or `0` to exit. Q8 shows a route, destination, then a particular scheduled pattern in order. Q6 and Q13 count or average actual event records by physical stop; they do not assume a bus followed any specific scheduled pattern.
