CREATE TABLE sources (
 id VARCHAR(80) PRIMARY KEY, version INT NOT NULL DEFAULT 1, deleted BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE TABLE jobs (
 mode VARCHAR(10) NOT NULL, resource_id VARCHAR(80) NOT NULL, source_version INT NOT NULL,
 language VARCHAR(10) NOT NULL, owner VARCHAR(80), fence BIGINT NOT NULL DEFAULT 0,
 lease_until DATETIME(6), status VARCHAR(12) NOT NULL DEFAULT 'PENDING', result VARCHAR(100),
 PRIMARY KEY(mode, resource_id, source_version, language)
);
