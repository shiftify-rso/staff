-- Runs as the container's superuser before the service starts, like the users from charts/service-db.
CREATE ROLE staff LOGIN PASSWORD 'staff';
CREATE ROLE staff_debezium LOGIN PASSWORD 'staff_debezium';
ALTER DATABASE staff OWNER TO staff;
