DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_catalog.pg_roles WHERE rolname = 'cloudsqliamserviceaccount') THEN
        GRANT USAGE ON SCHEMA public TO "cloudsqliamserviceaccount";
        GRANT SELECT ON ALL TABLES IN SCHEMA public TO "cloudsqliamserviceaccount";
        GRANT SELECT ON ALL SEQUENCES IN SCHEMA public TO "cloudsqliamserviceaccount";
    ELSE
        RAISE NOTICE 'Skipping behandling grants: role cloudsqliamserviceaccount does not exist';
    END IF;
END;
$$;
