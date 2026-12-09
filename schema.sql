-- Drops any existing transit tables in the pulokhma schema and creates the 9-table schema from scratch.
SET XACT_ABORT ON;

IF SCHEMA_ID(N'pulokhma') IS NULL
    THROW 50000, 'Create the pulokhma schema in the target database first.', 1;

BEGIN TRANSACTION;

IF OBJECT_ID(N'pulokhma.Pass_Up_Event', N'U') IS NOT NULL
    DROP TABLE pulokhma.Pass_Up_Event;
IF OBJECT_ID(N'pulokhma.Performance_Event', N'U') IS NOT NULL
    DROP TABLE pulokhma.Performance_Event;
IF OBJECT_ID(N'pulokhma.Stop_Event', N'U') IS NOT NULL
    DROP TABLE pulokhma.Stop_Event;
IF OBJECT_ID(N'pulokhma.Route_Stop', N'U') IS NOT NULL
    DROP TABLE pulokhma.Route_Stop;
IF OBJECT_ID(N'pulokhma.Route_Pattern', N'U') IS NOT NULL
    DROP TABLE pulokhma.Route_Pattern;
IF OBJECT_ID(N'pulokhma.Weather', N'U') IS NOT NULL
    DROP TABLE pulokhma.Weather;
IF OBJECT_ID(N'pulokhma.[Date]', N'U') IS NOT NULL
    DROP TABLE pulokhma.[Date];
IF OBJECT_ID(N'pulokhma.Bus_Stop', N'U') IS NOT NULL
    DROP TABLE pulokhma.Bus_Stop;
IF OBJECT_ID(N'pulokhma.Route', N'U') IS NOT NULL
    DROP TABLE pulokhma.Route;

CREATE TABLE pulokhma.Route (
    route_number        VARCHAR(10) NOT NULL,
    route_destination   VARCHAR(100) NOT NULL,
    route_name          VARCHAR(100) NOT NULL,
    PRIMARY KEY (route_number, route_destination)
);

CREATE TABLE pulokhma.Bus_Stop (
    stop_number INT         NOT NULL PRIMARY KEY,
    location    VARCHAR(60) NOT NULL
);

CREATE TABLE pulokhma.[Date] (
    [date]      DATE        NOT NULL PRIMARY KEY,
    day_of_week VARCHAR(10) NOT NULL,
    is_holiday  BIT         NOT NULL
);

CREATE TABLE pulokhma.Route_Pattern (
    pattern_id          INT             NOT NULL PRIMARY KEY,
    route_number        VARCHAR(10)     NOT NULL,
    route_destination   VARCHAR(100)    NOT NULL,
    FOREIGN KEY (route_number, route_destination) REFERENCES pulokhma.Route(route_number, route_destination)
);

CREATE TABLE pulokhma.Route_Stop (
    pattern_id          INT             NOT NULL,
    sequence_number     INT             NOT NULL,
    stop_number         INT             NOT NULL,
    PRIMARY KEY (pattern_id, sequence_number),
    FOREIGN KEY (pattern_id) REFERENCES pulokhma.Route_Pattern(pattern_id),
    FOREIGN KEY (stop_number) REFERENCES pulokhma.Bus_Stop(stop_number)
);

CREATE TABLE pulokhma.Weather (
    observation_time    DATETIME2(0)    NOT NULL PRIMARY KEY,
    [date]              DATE            NOT NULL REFERENCES pulokhma.[Date]([date]),
    temperature         DECIMAL(4,1) NULL,
    dew_point           DECIMAL(4,1) NULL,
    wind_chill          DECIMAL(4,1) NULL,
    precip_amount       DECIMAL(5,1) NULL,
    wind_speed          DECIMAL(5,1) NULL,
    visibility          DECIMAL(4,1) NULL,
    weather_type        VARCHAR(60)  NULL
);

CREATE TABLE pulokhma.Stop_Event (
    event_id            BIGINT          NOT NULL PRIMARY KEY,
    schedule_time       DATETIME2(0)    NOT NULL,
    schedule_type       VARCHAR(10)     NOT NULL CHECK (schedule_type IN ('Weekday', 'Saturday', 'Sunday')),
    route_number        VARCHAR(10)     NOT NULL,
    route_destination   VARCHAR(100)    NOT NULL,
    stop_number         INT             NOT NULL,
    [date]              DATE            NOT NULL REFERENCES pulokhma.[Date]([date]),
    observation_time    DATETIME2(0)    NOT NULL REFERENCES pulokhma.Weather(observation_time),
    FOREIGN KEY (route_number, route_destination) REFERENCES pulokhma.Route(route_number, route_destination),
    FOREIGN KEY (stop_number) REFERENCES pulokhma.Bus_Stop(stop_number)
);

CREATE TABLE pulokhma.Performance_Event (
    event_id  BIGINT NOT NULL PRIMARY KEY REFERENCES pulokhma.Stop_Event(event_id),
    deviation INT    NOT NULL
);

CREATE TABLE pulokhma.Pass_Up_Event (
    event_id        BIGINT       NOT NULL PRIMARY KEY REFERENCES pulokhma.Stop_Event(event_id),
    pass_up_type    VARCHAR(100) NOT NULL CHECK (pass_up_type IN ('Bus Full', 'Wheelchair Accommodation'))
);

COMMIT TRANSACTION;
GO
