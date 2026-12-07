-- Role PostgreSQL strictement en lecture seule pour l'Agent IA Administrateur
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'ferme_ai_ro') THEN
        CREATE ROLE ferme_ai_ro LOGIN PASSWORD 'ferme_ai_ro_pass';
    END IF;
END
$$;

GRANT CONNECT ON DATABASE gestion_fermes TO ferme_ai_ro;
GRANT USAGE ON SCHEMA public TO ferme_ai_ro;

-- Autoriser uniquement la lecture (SELECT) sur toutes les tables et vues existantes et futures
GRANT SELECT ON ALL TABLES IN SCHEMA public TO ferme_ai_ro;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON TABLES TO ferme_ai_ro;

-- Révoquer explicitement toute écriture
REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON ALL TABLES IN SCHEMA public FROM ferme_ai_ro;