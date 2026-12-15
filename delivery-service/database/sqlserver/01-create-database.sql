/*
  CampusDash Delivery & Notification Service - SQL Server setup (run once, as a sysadmin such as "sa").

  Creates:
    - database  campusdash_delivery  (UTF-8 collation, so VARCHAR columns store any language)
    - login/user campusdash_delivery_app with rights ONLY on this database
  The tables are then created automatically by Flyway when the service starts.

  Requirements: SQL Server 2019 or later (for the _UTF8 collation), SQL Server authentication enabled
  ("SQL Server and Windows Authentication mode").

  Usage (sqlcmd):
    sqlcmd -S localhost -U sa -P "<sa password>" -C -v APP_PASSWORD="<strong password>" -i 01-create-database.sql
  For a named instance such as SQLEXPRESS use -S localhost\SQLEXPRESS.
*/

IF DB_ID(N'campusdash_delivery') IS NULL
BEGIN
    CREATE DATABASE campusdash_delivery COLLATE Latin1_General_100_CI_AS_SC_UTF8;
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.server_principals WHERE name = N'campusdash_delivery_app')
BEGIN
    CREATE LOGIN campusdash_delivery_app
        WITH PASSWORD = N'$(APP_PASSWORD)',
             DEFAULT_DATABASE = campusdash_delivery,
             CHECK_POLICY = ON;
END
GO

USE campusdash_delivery;
GO

IF NOT EXISTS (SELECT 1 FROM sys.database_principals WHERE name = N'campusdash_delivery_app')
BEGIN
    CREATE USER campusdash_delivery_app FOR LOGIN campusdash_delivery_app;
END
GO

-- Flyway needs DDL rights to create and migrate the schema; the service reads and writes its own tables.
ALTER ROLE db_ddladmin   ADD MEMBER campusdash_delivery_app;
ALTER ROLE db_datareader ADD MEMBER campusdash_delivery_app;
ALTER ROLE db_datawriter ADD MEMBER campusdash_delivery_app;
GO

PRINT 'campusdash_delivery is ready. Start delivery-service with DELIVERY_DB_PASSWORD set to the app password.';
GO
