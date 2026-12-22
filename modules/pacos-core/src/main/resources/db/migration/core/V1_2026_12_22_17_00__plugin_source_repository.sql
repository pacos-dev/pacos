ALTER TABLE APP_PLUGIN ALTER COLUMN REPO_URL VARCHAR(2048);
UPDATE APP_PLUGIN
SET REPO_URL = 'https://repo.pacos.dev/repository/pacos-maven-repo';
