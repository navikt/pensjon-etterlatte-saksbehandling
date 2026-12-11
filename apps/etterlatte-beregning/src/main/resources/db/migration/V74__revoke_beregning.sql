DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_catalog.pg_roles WHERE rolname = 'cloudsqliamserviceaccount') THEN
        REVOKE USAGE ON SCHEMA public FROM "cloudsqliamserviceaccount";
        REVOKE SELECT ON ALL TABLES IN SCHEMA public FROM "cloudsqliamserviceaccount";
        REVOKE SELECT ON ALL SEQUENCES IN SCHEMA public FROM "cloudsqliamserviceaccount";
    ELSE
        RAISE NOTICE 'Skipping beregning revokes: role cloudsqliamserviceaccount does not exist';
    END IF;
END;
$$;
