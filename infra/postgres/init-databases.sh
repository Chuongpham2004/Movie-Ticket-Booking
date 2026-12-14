#!/bin/sh
# Runs once, when the data volume is first created. Each service owns one database and one login
# that cannot connect to the others.
set -eu

create_database() {
  psql -v ON_ERROR_STOP=1 --username postgres --set=name="$1" --set=password="$2" <<'SQL'
CREATE ROLE :"name" LOGIN PASSWORD :'password';
CREATE DATABASE :"name" OWNER :"name";
REVOKE ALL ON DATABASE :"name" FROM PUBLIC;
SQL
}

create_database identity "$IDENTITY_DB_PASSWORD"
create_database movie "$MOVIE_DB_PASSWORD"
create_database cinema "$CINEMA_DB_PASSWORD"
create_database schedule "$SCHEDULE_DB_PASSWORD"
create_database booking "$BOOKING_DB_PASSWORD"
create_database payment "$PAYMENT_DB_PASSWORD"
create_database notification "$NOTIFICATION_DB_PASSWORD"
