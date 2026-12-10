DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_catalog.pg_roles WHERE rolname = 'cloudsqliamserviceaccount') THEN
        REVOKE USAGE ON SCHEMA public FROM "cloudsqliamserviceaccount";
        REVOKE INSERT ON ALL TABLES IN SCHEMA public FROM "cloudsqliamserviceaccount";
        REVOKE UPDATE ON ALL SEQUENCES IN SCHEMA public FROM "cloudsqliamserviceaccount";
    ELSE
        RAISE NOTICE 'Skipping behandling revokes: role cloudsqliamserviceaccount does not exist';
    END IF;
END;
$$;
